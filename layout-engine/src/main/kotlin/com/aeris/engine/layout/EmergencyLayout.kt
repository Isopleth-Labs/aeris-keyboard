package com.aeris.engine.layout

import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyCodes
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.CompiledRow
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.presets.LayoutPresetRepository

/**
 * EmergencyLayout is the compiled, zero-I/O in-memory keyboard layout singleton.
 * It provides unbreakable typing fallback under any persistent state failure,
 * while supporting dynamic layout options reflow (number row, password override, email/URI adaptation).
 */
object EmergencyLayout {

    const val VIRTUAL_WIDTH = 1000f
    const val VIRTUAL_HEIGHT = 508f

    val alphaLowerLayout: CompiledLayout by lazy {
        buildLayout(
            id = "emergency_alpha_lower",
            name = "Emergency QWERTY Lower",
            row1Chars = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            row2Chars = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            row3Chars = listOf("z", "x", "c", "v", "b", "n", "m"),
            shiftLabel = "⇧",
            shiftType = KeyType.SHIFT,
            symbolSwitchLabel = "?123",
            symbolSwitchType = KeyType.SYMBOL_SWITCH,
            options = LayoutOptions()
        )
    }

    val alphaUpperLayout: CompiledLayout by lazy {
        buildLayout(
            id = "emergency_alpha_upper",
            name = "Emergency QWERTY Upper",
            row1Chars = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
            row2Chars = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
            row3Chars = listOf("Z", "X", "C", "V", "B", "N", "M"),
            shiftLabel = "⇪",
            shiftType = KeyType.SHIFT,
            symbolSwitchLabel = "?123",
            symbolSwitchType = KeyType.SYMBOL_SWITCH,
            options = LayoutOptions()
        )
    }

    val symbols1Layout: CompiledLayout by lazy {
        buildLayout(
            id = "emergency_symbols_1",
            name = "Emergency Symbols 1",
            row1Chars = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            row2Chars = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
            row3Chars = listOf("*", "\"", "'", ":", ";", "!", "?"),
            shiftLabel = "=\\<",
            shiftType = KeyType.ALT_SYMBOL_SWITCH,
            symbolSwitchLabel = "ABC",
            symbolSwitchType = KeyType.SYMBOL_SWITCH,
            options = LayoutOptions()
        )
    }

    val symbols2Layout: CompiledLayout by lazy {
        buildLayout(
            id = "emergency_symbols_2",
            name = "Emergency Symbols 2",
            row1Chars = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
            row2Chars = listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"),
            row3Chars = listOf("©", "®", "™", "✓", "[", "]", "<"),
            shiftLabel = "?123",
            shiftType = KeyType.ALT_SYMBOL_SWITCH,
            symbolSwitchLabel = "ABC",
            symbolSwitchType = KeyType.SYMBOL_SWITCH,
            options = LayoutOptions()
        )
    }

    fun getLayoutFor(
        layerType: LayerType,
        options: LayoutOptions = LayoutOptions()
    ): CompiledLayout {
        if (options.layoutMode == com.aeris.core.model.session.EditorLayoutMode.PHONE) {
            return LayoutPresetRepository.createPhoneLayout(options, options.imeAction)
        }
        if (options.layoutMode == com.aeris.core.model.session.EditorLayoutMode.NUMBER) {
            return LayoutPresetRepository.createNumberLayout(options, options.numericConfig, options.imeAction)
        }

        if (options == LayoutOptions()) {
            return when (layerType) {
                LayerType.ALPHA_LOWER -> alphaLowerLayout
                LayerType.ALPHA_UPPER -> alphaUpperLayout
                LayerType.SYMBOLS_1 -> symbols1Layout
                LayerType.SYMBOLS_2 -> symbols2Layout
            }
        }

        return when (layerType) {
            LayerType.ALPHA_LOWER -> buildLayout(
                id = "emergency_alpha_lower",
                name = "Emergency QWERTY Lower",
                row1Chars = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                row2Chars = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
                row3Chars = listOf("z", "x", "c", "v", "b", "n", "m"),
                shiftLabel = "⇧",
                shiftType = KeyType.SHIFT,
                symbolSwitchLabel = "?123",
                symbolSwitchType = KeyType.SYMBOL_SWITCH,
                options = options
            )
            LayerType.ALPHA_UPPER -> buildLayout(
                id = "emergency_alpha_upper",
                name = "Emergency QWERTY Upper",
                row1Chars = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
                row2Chars = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
                row3Chars = listOf("Z", "X", "C", "V", "B", "N", "M"),
                shiftLabel = "⇪",
                shiftType = KeyType.SHIFT,
                symbolSwitchLabel = "?123",
                symbolSwitchType = KeyType.SYMBOL_SWITCH,
                options = options
            )
            LayerType.SYMBOLS_1 -> buildLayout(
                id = "emergency_symbols_1",
                name = "Emergency Symbols 1",
                row1Chars = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                row2Chars = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
                row3Chars = listOf("*", "\"", "'", ":", ";", "!", "?"),
                shiftLabel = "=\\<",
                shiftType = KeyType.ALT_SYMBOL_SWITCH,
                symbolSwitchLabel = "ABC",
                symbolSwitchType = KeyType.SYMBOL_SWITCH,
                options = options
            )
            LayerType.SYMBOLS_2 -> buildLayout(
                id = "emergency_symbols_2",
                name = "Emergency Symbols 2",
                row1Chars = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
                row2Chars = listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"),
                row3Chars = listOf("©", "®", "™", "✓", "[", "]", "<"),
                shiftLabel = "?123",
                shiftType = KeyType.ALT_SYMBOL_SWITCH,
                symbolSwitchLabel = "ABC",
                symbolSwitchType = KeyType.SYMBOL_SWITCH,
                options = options
            )
        }
    }

    private fun buildLayout(
        id: String,
        name: String,
        row1Chars: List<String>,
        row2Chars: List<String>,
        row3Chars: List<String>,
        shiftLabel: String,
        shiftType: KeyType,
        symbolSwitchLabel: String,
        symbolSwitchType: KeyType,
        options: LayoutOptions
    ): CompiledLayout {
        val totalBounds = AerisRect(0f, 0f, VIRTUAL_WIDTH, VIRTUAL_HEIGHT)
        val rows = mutableListOf<CompiledRow>()

        val hasNumberRow = options.effectiveShowNumberRow
        val numRowHeightRatio = 0.88f
        val totalRowWeight = if (hasNumberRow) (4f + numRowHeightRatio) else 4f
        val topBreathingRoom = if (hasNumberRow) (VIRTUAL_HEIGHT * 0.015f) else 0f
        val usableVirtualHeight = VIRTUAL_HEIGHT - topBreathingRoom
        val alphaRowHeight = usableVirtualHeight / totalRowWeight
        val numRowHeight = alphaRowHeight * numRowHeightRatio
        var currentRowY = topBreathingRoom

        // Optional Number Row (Row 0: 1 2 3 4 5 6 7 8 9 0)
        if (hasNumberRow) {
            val numKeys = mutableListOf<CompiledKey>()
            val digits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
            val numKeyWidth = VIRTUAL_WIDTH / digits.size
            for ((idx, digit) in digits.withIndex()) {
                val left = idx * numKeyWidth
                val rect = AerisRect(left, currentRowY, left + numKeyWidth, currentRowY + numRowHeight)
                numKeys.add(
                    CompiledKey(
                        id = KeyId("${id}_num_$idx"),
                        type = KeyType.CHARACTER,
                        primaryLabel = digit,
                        commitText = digit,
                        visualBounds = rect,
                        touchBounds = rect
                    )
                )
            }
            rows.add(CompiledRow("row_number", AerisRect(0f, currentRowY, VIRTUAL_WIDTH, currentRowY + numRowHeight), numKeys))
            currentRowY += numRowHeight
        }

        // Row 1 (10 keys, each 100 units wide)
        val r1Keys = mutableListOf<CompiledKey>()
        val r1KeyWidth = VIRTUAL_WIDTH / row1Chars.size
        for ((idx, char) in row1Chars.withIndex()) {
            val left = idx * r1KeyWidth
            val rect = AerisRect(left, currentRowY, left + r1KeyWidth, currentRowY + alphaRowHeight)
            r1Keys.add(
                CompiledKey(
                    id = KeyId("${id}_k1_$idx"),
                    type = KeyType.CHARACTER,
                    primaryLabel = char,
                    commitText = char,
                    visualBounds = rect,
                    touchBounds = rect
                )
            )
        }
        rows.add(CompiledRow("row_1", AerisRect(0f, currentRowY, VIRTUAL_WIDTH, currentRowY + alphaRowHeight), r1Keys))
        currentRowY += alphaRowHeight

        // Row 2 (Centered, with padding if < 10 keys)
        val r2Keys = mutableListOf<CompiledKey>()
        val r2TotalWidth = VIRTUAL_WIDTH
        val r2KeyWidth = r2TotalWidth / 10f
        val r2Indent = (VIRTUAL_WIDTH - (row2Chars.size * r2KeyWidth)) / 2f
        for ((idx, char) in row2Chars.withIndex()) {
            val left = r2Indent + (idx * r2KeyWidth)
            val rect = AerisRect(left, currentRowY, left + r2KeyWidth, currentRowY + alphaRowHeight)
            r2Keys.add(
                CompiledKey(
                    id = KeyId("${id}_k2_$idx"),
                    type = KeyType.CHARACTER,
                    primaryLabel = char,
                    commitText = char,
                    visualBounds = rect,
                    touchBounds = rect
                )
            )
        }
        rows.add(CompiledRow("row_2", AerisRect(0f, currentRowY, VIRTUAL_WIDTH, currentRowY + alphaRowHeight), r2Keys))
        currentRowY += alphaRowHeight

        // Row 3: Special/Shift (1.50w) + 7 chars (1w each) + Backspace (1.50w)
        val r3Keys = mutableListOf<CompiledKey>()
        val baseUnit = VIRTUAL_WIDTH / 10f
        val specialWidth = baseUnit * 1.50f
        var currentX = 0f

        // Shift / Left Action
        val shiftRect = AerisRect(currentX, currentRowY, currentX + specialWidth, currentRowY + alphaRowHeight)
        r3Keys.add(
            CompiledKey(
                id = KeyId("${id}_shift"),
                type = shiftType,
                code = KeyCodes.CODE_SHIFT,
                primaryLabel = shiftLabel,
                commitText = null,
                visualBounds = shiftRect,
                touchBounds = shiftRect,
                isModifier = true
            )
        )
        currentX += specialWidth

        // 7 middle characters
        for ((idx, char) in row3Chars.withIndex()) {
            val rect = AerisRect(currentX, currentRowY, currentX + baseUnit, currentRowY + alphaRowHeight)
            r3Keys.add(
                CompiledKey(
                    id = KeyId("${id}_k3_$idx"),
                    type = KeyType.CHARACTER,
                    primaryLabel = char,
                    commitText = char,
                    visualBounds = rect,
                    touchBounds = rect
                )
            )
            currentX += baseUnit
        }

        // Backspace
        val backspaceRect = AerisRect(currentX, currentRowY, VIRTUAL_WIDTH, currentRowY + alphaRowHeight)
        r3Keys.add(
            CompiledKey(
                id = KeyId("${id}_backspace"),
                type = KeyType.BACKSPACE,
                code = KeyCodes.CODE_BACKSPACE,
                primaryLabel = "⌫",
                commitText = null,
                visualBounds = backspaceRect,
                touchBounds = backspaceRect,
                isModifier = true
            )
        )
        rows.add(CompiledRow("row_3", AerisRect(0f, currentRowY, VIRTUAL_WIDTH, currentRowY + alphaRowHeight), r3Keys))
        currentRowY += alphaRowHeight

        // Row 4: Bottom utility row with dynamic Spacebar reflow and context adaptation
        val r4Keys = mutableListOf<CompiledKey>()
        var r4X = 0f

        val hasEmoji = options.showEmojiKey && !options.isEmailContext && !options.isUriContext
        val hasGlobe = options.showLanguageSwitchKey && !options.isEmailContext && !options.isUriContext
        val commaChar = when {
            options.isEmailContext -> "@"
            options.isUriContext -> "/"
            else -> ","
        }
        val showCommaSlot = options.showCommaKey || options.isEmailContext || options.isUriContext

        val symWidth = when {
            hasEmoji && hasGlobe -> baseUnit * 1.25f
            hasEmoji || hasGlobe -> baseUnit * 1.30f
            else -> baseUnit * 1.40f
        }
        val extraWidth = when {
            hasEmoji && hasGlobe -> baseUnit * 0.85f
            hasEmoji || hasGlobe -> baseUnit * 0.95f
            else -> baseUnit * 1.00f
        }
        val langWidth = extraWidth
        val emojiWidth = extraWidth
        val commaWidth = extraWidth
        val periodWidth = extraWidth
        val enterWidth = baseUnit * 1.45f

        // Calculate space width by subtracting fixed widths of active keys
        var otherFixedKeysWidth = symWidth + enterWidth
        if (hasGlobe) otherFixedKeysWidth += langWidth
        if (showCommaSlot) otherFixedKeysWidth += commaWidth
        if (hasEmoji) otherFixedKeysWidth += emojiWidth
        if (options.showPeriodKey) otherFixedKeysWidth += periodWidth
        val spaceWidth = (VIRTUAL_WIDTH - otherFixedKeysWidth).coerceAtLeast(baseUnit * 3.5f)

        // 1. Symbol Switch
        val symSwitchRect = AerisRect(r4X, currentRowY, r4X + symWidth, VIRTUAL_HEIGHT)
        r4Keys.add(
            CompiledKey(
                id = KeyId("${id}_sym_switch"),
                type = symbolSwitchType,
                code = KeyCodes.CODE_SYMBOL_SWITCH,
                primaryLabel = symbolSwitchLabel,
                commitText = null,
                visualBounds = symSwitchRect,
                touchBounds = symSwitchRect,
                isModifier = true
            )
        )
        r4X += symWidth

        // 2. Language Switch (Conditional, suppressed in Email/URI to prioritize @ and /)
        if (hasGlobe) {
            val langRect = AerisRect(r4X, currentRowY, r4X + langWidth, VIRTUAL_HEIGHT)
            val variants = options.enabledLanguageTags.ifEmpty { listOf("en-US", "hi-IN") }
            r4Keys.add(
                CompiledKey(
                    id = KeyId("${id}_lang_switch"),
                    type = KeyType.LANGUAGE_SWITCH,
                    primaryLabel = "🌐",
                    secondaryLabel = options.activeLanguageTag,
                    commitText = null,
                    visualBounds = langRect,
                    touchBounds = langRect,
                    longPressVariants = variants,
                    isModifier = true
                )
            )
            r4X += langWidth
        }

        // 3. Comma / Dedicated Context Key (@ for Email, / for URI)
        if (showCommaSlot) {
            val commaRect = AerisRect(r4X, currentRowY, r4X + commaWidth, VIRTUAL_HEIGHT)
            r4Keys.add(
                CompiledKey(
                    id = KeyId("${id}_comma"),
                    type = KeyType.CHARACTER,
                    primaryLabel = commaChar,
                    commitText = commaChar,
                    visualBounds = commaRect,
                    touchBounds = commaRect
                )
            )
            r4X += commaWidth
        }

        // 4. Emoji Key (Conditional)
        if (hasEmoji) {
            val emojiRect = AerisRect(r4X, currentRowY, r4X + emojiWidth, VIRTUAL_HEIGHT)
            r4Keys.add(
                CompiledKey(
                    id = KeyId("${id}_emoji"),
                    type = KeyType.ACTION_EMOJI,
                    primaryLabel = "😊",
                    commitText = null,
                    visualBounds = emojiRect,
                    touchBounds = emojiRect,
                    isModifier = true
                )
            )
            r4X += emojiWidth
        }

        val resolvedSpaceLabel = when (options.activeLanguageTag) {
            "hi-IN" -> "हिन्दी"
            "mr-IN" -> "मराठी"
            "gu-IN" -> "ગુજરાતી"
            "pa-IN" -> "ਪੰਜਾਬੀ"
            else -> "English (US)"
        }

        // 5. Space (Dynamic width reflow)
        val spaceRect = AerisRect(r4X, currentRowY, r4X + spaceWidth, VIRTUAL_HEIGHT)
        r4Keys.add(
            CompiledKey(
                id = KeyId("${id}_space"),
                type = KeyType.SPACE,
                code = KeyCodes.CODE_SPACE,
                primaryLabel = resolvedSpaceLabel,
                commitText = " ",
                visualBounds = spaceRect,
                touchBounds = spaceRect
            )
        )
        r4X += spaceWidth

        // 6. Period (Conditional)
        if (options.showPeriodKey) {
            val periodRect = AerisRect(r4X, currentRowY, r4X + periodWidth, VIRTUAL_HEIGHT)
            r4Keys.add(
                CompiledKey(
                    id = KeyId("${id}_period"),
                    type = KeyType.CHARACTER,
                    primaryLabel = ".",
                    commitText = ".",
                    visualBounds = periodRect,
                    touchBounds = periodRect
                )
            )
            r4X += periodWidth
        }

        // 7. Enter (Terminates at VIRTUAL_WIDTH)
        val enterRect = AerisRect(r4X, currentRowY, VIRTUAL_WIDTH, VIRTUAL_HEIGHT)
        r4Keys.add(
            CompiledKey(
                id = KeyId("${id}_enter"),
                type = KeyType.ENTER,
                code = KeyCodes.CODE_ENTER,
                primaryLabel = "↵",
                commitText = "\n",
                visualBounds = enterRect,
                touchBounds = enterRect,
                isModifier = true,
                isAction = true
            )
        )
        rows.add(CompiledRow("row_4", AerisRect(0f, currentRowY, VIRTUAL_WIDTH, VIRTUAL_HEIGHT), r4Keys))

        return CompiledLayout(
            id = id,
            name = name,
            localeTag = "en-US",
            bounds = totalBounds,
            keybedHeightDp = LayoutPresetRepository.fixedKeybedHeight(options, rows.size),
            rows = rows
        )
    }
}
