package com.aeris.ime.parser

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.session.NumericConfig
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * EditorContextParser owns the translation of Android EditorInfo and inputType
 * bitmasks into strongly-typed, immutable Aeris EditorContext configurations.
 */
object EditorContextParser {

    fun parse(info: EditorInfo?): EditorContext {
        if (info == null) {
            return EditorContext()
        }

        val inputType = info.inputType
        val classInt = inputType and InputType.TYPE_MASK_CLASS
        val variationInt = inputType and InputType.TYPE_MASK_VARIATION

        val inputClass = when (classInt) {
            InputType.TYPE_CLASS_PHONE -> InputClass.PHONE
            InputType.TYPE_CLASS_NUMBER -> InputClass.NUMBER
            InputType.TYPE_CLASS_DATETIME -> InputClass.DATETIME
            InputType.TYPE_CLASS_TEXT -> InputClass.TEXT
            else -> InputClass.OTHER
        }

        val isDecimal = (inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0
        val isSigned = (inputType and InputType.TYPE_NUMBER_FLAG_SIGNED) != 0
        val decimalSeparator = DecimalFormatSymbols.getInstance(Locale.getDefault()).decimalSeparator.toString()

        val numericConfig = NumericConfig(
            isDecimal = isDecimal,
            isSigned = isSigned,
            decimalSeparator = decimalSeparator
        )

        val variation = when (classInt) {
            InputType.TYPE_CLASS_NUMBER -> {
                when (variationInt) {
                    InputType.TYPE_NUMBER_VARIATION_PASSWORD -> InputVariation.PASSWORD
                    else -> InputVariation.NORMAL
                }
            }
            InputType.TYPE_CLASS_TEXT -> {
                when (variationInt) {
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> InputVariation.EMAIL
                    InputType.TYPE_TEXT_VARIATION_URI -> InputVariation.URI
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> InputVariation.PASSWORD
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> InputVariation.VISIBLE_PASSWORD
                    InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS -> InputVariation.POSTAL_ADDRESS
                    InputType.TYPE_TEXT_VARIATION_FILTER -> InputVariation.FILTER
                    else -> InputVariation.NORMAL
                }
            }
            else -> InputVariation.NORMAL
        }

        val layoutMode = when (inputClass) {
            InputClass.PHONE -> EditorLayoutMode.PHONE
            InputClass.NUMBER -> EditorLayoutMode.NUMBER
            InputClass.TEXT -> {
                when (variation) {
                    InputVariation.PASSWORD, InputVariation.VISIBLE_PASSWORD -> EditorLayoutMode.PASSWORD
                    InputVariation.EMAIL -> EditorLayoutMode.EMAIL
                    InputVariation.URI -> EditorLayoutMode.URI
                    else -> EditorLayoutMode.TEXT
                }
            }
            else -> EditorLayoutMode.TEXT
        }

        val actionInt = info.imeOptions and (EditorInfo.IME_MASK_ACTION or EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        val imeAction = when (actionInt) {
            EditorInfo.IME_ACTION_GO -> ImeAction.GO
            EditorInfo.IME_ACTION_SEARCH -> ImeAction.SEARCH
            EditorInfo.IME_ACTION_SEND -> ImeAction.SEND
            EditorInfo.IME_ACTION_NEXT -> ImeAction.NEXT
            EditorInfo.IME_ACTION_DONE -> ImeAction.DONE
            EditorInfo.IME_ACTION_PREVIOUS -> ImeAction.PREVIOUS
            else -> {
                if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
                    ImeAction.NONE
                } else {
                    ImeAction.ENTER
                }
            }
        }

        val isNoPersonalizedLearning = (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        val isSensitive = variation == InputVariation.PASSWORD ||
                variation == InputVariation.VISIBLE_PASSWORD ||
                (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 ||
                isNoPersonalizedLearning

        val isAllowedForCapitalization = inputClass == InputClass.TEXT &&
                !isSensitive &&
                variation != InputVariation.EMAIL &&
                variation != InputVariation.URI &&
                variation != InputVariation.FILTER

        val autoCapSetting = RuntimeKeyboardConfigStore.config.value.autoCapitalization
        val capitalizationFlags = if (isAllowedForCapitalization) {
            val capChars = (inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0
            val capWords = autoCapSetting && (inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0
            val capSentences = autoCapSetting && (inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
            com.aeris.core.model.session.CapitalizationFlags(
                capCharacters = capChars,
                capWords = capWords,
                capSentences = capSentences
            )
        } else {
            com.aeris.core.model.session.CapitalizationFlags()
        }

        return EditorContext(
            layoutMode = layoutMode,
            inputClass = inputClass,
            variation = variation,
            imeAction = imeAction,
            isSensitive = isSensitive,
            isMultiline = (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0,
            numericConfig = numericConfig,
            packageName = info.packageName ?: "",
            capitalizationFlags = capitalizationFlags
        )
    }
}
