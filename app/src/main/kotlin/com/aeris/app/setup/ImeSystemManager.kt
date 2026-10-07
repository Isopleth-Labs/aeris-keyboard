package com.aeris.app.setup

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

enum class ImeSetupState {
    AERIS_NOT_ENABLED,
    AERIS_ENABLED_NOT_SELECTED,
    AERIS_ENABLED_AND_SELECTED,
    PREVIOUSLY_COMPLETED_BUT_LATER_DISABLED
}

interface ImeSystemManager {
    fun isAerisEnabled(): Boolean
    fun isAerisSelected(): Boolean
    fun createEnableIntent(): Intent
    fun showInputMethodPicker(): Boolean
    fun getAerisComponentName(): ComponentName
}

class AndroidImeSystemManager(
    private val context: Context,
    private val imeServiceClassName: String = "com.aeris.ime.service.AerisInputMethodService"
) : ImeSystemManager {

    private val aerisComponent = ComponentName(context.packageName, imeServiceClassName)

    override fun getAerisComponentName(): ComponentName = aerisComponent

    override fun isAerisEnabled(): Boolean {
        return try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                ?: return false
            val enabledList = imm.enabledInputMethodList ?: return false
            enabledList.any { imi ->
                isExactComponentMatch(imi.id, aerisComponent)
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun isAerisSelected(): Boolean {
        return try {
            val raw = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            isExactComponentMatch(raw, aerisComponent)
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun parseComponent(raw: String?): Pair<String, String>? {
            if (raw.isNullOrBlank()) return null
            val sep = raw.indexOf('/')
            if (sep <= 0 || sep + 1 >= raw.length) return null
            val pkg = raw.substring(0, sep)
            var cls = raw.substring(sep + 1)
            if (cls.startsWith(".")) {
                cls = pkg + cls
            }
            if (pkg.contains('/') || cls.contains('/')) return null
            return Pair(pkg, cls)
        }

        fun isExactComponentMatch(
            raw: String?,
            expectedPackage: String,
            expectedClass: String
        ): Boolean {
            if (raw.isNullOrBlank()) return false
            return try {
                val fromAndroid = ComponentName.unflattenFromString(raw)
                if (fromAndroid != null) {
                    fromAndroid.packageName == expectedPackage && fromAndroid.className == expectedClass
                } else {
                    val parsed = parseComponent(raw) ?: return false
                    parsed.first == expectedPackage && parsed.second == expectedClass
                }
            } catch (_: Throwable) {
                val parsed = parseComponent(raw) ?: return false
                parsed.first == expectedPackage && parsed.second == expectedClass
            }
        }

        fun isExactComponentMatch(raw: String?, expected: ComponentName): Boolean {
            val expPkg = try { expected.packageName } catch (_: Throwable) { null }
            val expCls = try { expected.className } catch (_: Throwable) { null }
            return if (expPkg != null && expCls != null) {
                isExactComponentMatch(raw, expPkg, expCls)
            } else {
                false
            }
        }
    }

    override fun createEnableIntent(): Intent {
        return Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun showInputMethodPicker(): Boolean {
        return try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                ?: return false
            imm.showInputMethodPicker()
            true
        } catch (_: Exception) {
            false
        }
    }
}
