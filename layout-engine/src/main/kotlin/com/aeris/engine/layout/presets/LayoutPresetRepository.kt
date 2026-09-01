package com.aeris.engine.layout.presets

import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.KeyDefinition
import com.aeris.core.model.layout.KeyGeometry
import com.aeris.core.model.layout.KeyShape
import com.aeris.core.model.layout.LayerDefinition
import com.aeris.core.model.layout.LayoutDefinition
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.layout.RowDefinition
import com.aeris.core.model.session.LayerType

object LayoutPresetRepository {

    fun getPreset(
        presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT,
        options: LayoutOptions = LayoutOptions()
    ): LayoutDefinition {
        val geometry = getGeometry(presetId)
        val layers = mapOf(
            LayerType.ALPHA_LOWER to createAlphaLowerLayer(options),
            LayerType.ALPHA_UPPER to createAlphaUpperLayer(options),
            LayerType.SYMBOLS_1 to createSymbols1Layer(options),
            LayerType.SYMBOLS_2 to createSymbols2Layer(options)
        )
        return LayoutDefinition(
            presetId = presetId,
            name = presetId.displayName,
            geometry = geometry,
            layers = layers
        )
    }

    fun getGeometry(presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT): KeyGeometry {
        return KeyGeometry(
            keyHeightDp = 37.0f,
            horizontalGapDp = 5.0f,
            verticalGapDp = 5.0f,
            outerHorizontalPaddingDp = 10.0f,
            outerVerticalPaddingDp = 5.0f,
            cornerRadiusDp = 6.0f,
            keyShape = KeyShape.SOFT_RECT
        )
    }

    private val LOWER_VARIANTS: Map<Char, List<String>> = mapOf(
        'a' to listOf("á", "à", "â", "ä", "ã", "å", "ā", "æ"),
        'c' to listOf("ç", "ć", "č"),
        'd' to listOf("ð", "ď"),
        'e' to listOf("é", "è", "ê", "ë", "ē", "ė", "ę"),
        'g' to listOf("ğ"),
        'i' to listOf("í", "ì", "î", "ï", "ī", "į"),
        'l' to listOf("ł"),
        'n' to listOf("ñ", "ń"),
        'o' to listOf("ó", "ò", "ô", "ö", "õ", "ō", "ø", "œ"),
        'r' to listOf("ř"),
        's' to listOf("ß", "ś", "š", "$"),
        't' to listOf("þ", "ť"),
        'u' to listOf("ú", "ù", "û", "ü", "ū", "ų"),
        'y' to listOf("ý", "ÿ"),
        'z' to listOf("ź", "ż", "ž"),
        '0' to listOf("0", "°", "ⁿ", "∅"),
        '1' to listOf("1", "¹", "½", "⅓", "¼", "⅛"),
        '2' to listOf("2", "²", "⅔"),
        '3' to listOf("3", "³", "¾", "⅜"),
        '4' to listOf("4", "⁴"),
        '5' to listOf("5", "⅝"),
        '6' to listOf("6", "⁶"),
        '7' to listOf("7", "⅞"),
        '8' to listOf("8", "⁸"),
        '9' to listOf("9", "⁹"),
        '?' to listOf("¿", "⽀"),
        '!' to listOf("¡"),
        '$' to listOf("€", "£", "¥", "₹", "¢", "₽", "₩"),
        '%' to listOf("‰"),
        '-' to listOf("—", "–", "·"),
        '/' to listOf("\\"),
        '"' to listOf("“", "”", "„", "»", "«"),
        '\'' to listOf("‘", "’", "‚", "‹", "›")
    )

    private val UPPER_VARIANTS: Map<Char, List<String>> = LOWER_VARIANTS.map { (k, list) ->
        k.uppercaseChar() to list.map { it.uppercase() }
    }.toMap()

    private val ALPHA_FLICK_SYMBOLS: Map<Char, String> = mapOf(
        'q' to "1", 'w' to "2", 'e' to "3", 'r' to "4", 't' to "5",
        'y' to "6", 'u' to "7", 'i' to "8", 'o' to "9", 'p' to "0"
    )

    private fun createNumberRow(): RowDefinition {
        return RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            heightRatio = 0.88f,
            keys = "1234567890".map { char ->
                KeyDefinition(
                    id = KeyId("num_$char"),
                    type = KeyType.CHARACTER,
                    label = char.toString(),
                    commitText = char.toString(),
                    weight = 1.0f,
                    longPressVariants = LOWER_VARIANTS[char] ?: emptyList()
                )
            }
        )
    }

    private fun createBottomRow(
        symbolSwitchLabel: String,
        symbolSwitchType: KeyType,
        options: LayoutOptions
    ): RowDefinition {
        val symWeight = 1.00f
        val langWeight = 0.82f
        val commaWeight = 0.68f
        val periodWeight = 0.68f
        val enterWeight = 1.60f
        val spaceWeight = 4.50f

        val commaChar = when {
            options.isEmailContext -> "@"
            options.isUriContext -> "/"
            else -> ","
        }
        val showCommaSlot = options.showCommaKey || options.isEmailContext || options.isUriContext

        val keys = mutableListOf<KeyDefinition>()

        // 1. Symbol Switch (?123)
        keys.add(
            KeyDefinition(
                id = KeyId("key_symbol_switch"),
                type = symbolSwitchType,
                label = symbolSwitchLabel,
                weight = symWeight,
                isModifier = true
            )
        )

        // 2. Language Switch (🌐)
        if (options.showLanguageSwitchKey && !options.isEmailContext && !options.isUriContext) {
            keys.add(
                KeyDefinition(
                    id = KeyId("key_globe"),
                    type = KeyType.LANGUAGE_SWITCH,
                    label = "🌐",
                    weight = langWeight,
                    isModifier = true
                )
            )
        }

        // 3. Comma / Context symbol
        if (showCommaSlot) {
            keys.add(
                KeyDefinition(
                    id = KeyId("key_comma"),
                    type = KeyType.CHARACTER,
                    label = commaChar,
                    commitText = commaChar,
                    weight = commaWeight,
                    longPressVariants = if (commaChar == ",") listOf(";", ":", "'") else emptyList(),
                    flickSymbol = if (commaChar == ",") "?" else null
                )
            )
        }

        // 4. Space (Visually dominant English (US))
        keys.add(
            KeyDefinition(
                id = KeyId("key_space"),
                type = KeyType.SPACE,
                label = "English (US)",
                commitText = " ",
                weight = spaceWeight
            )
        )

        // 5. Period (.)
        if (options.showPeriodKey) {
            keys.add(
                KeyDefinition(
                    id = KeyId("key_period"),
                    type = KeyType.CHARACTER,
                    label = ".",
                    commitText = ".",
                    weight = periodWeight,
                    longPressVariants = listOf("!", "?", ",", "-", "@"),
                    flickSymbol = "!"
                )
            )
        }

        // 6. Enter (Stronger end-cap 1.60f)
        keys.add(
            KeyDefinition(
                id = KeyId("key_enter"),
                type = KeyType.ENTER,
                label = "↵",
                commitText = "\n",
                weight = enterWeight,
                isModifier = true,
                isAction = true
            )
        )

        return RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = keys)
    }

    private fun createAlphaLowerLayer(options: LayoutOptions): LayerDefinition {
        val rows = mutableListOf<RowDefinition>()

        if (options.effectiveShowNumberRow) {
            rows.add(createNumberRow())
        }

        // Row 1: Q W E R T Y U I O P (10 keys)
        rows.add(
            RowDefinition(
                leadingInsetDp = 0f,
                trailingInsetDp = 0f,
                keys = "qwertyuiop".map { char ->
                    KeyDefinition(
                        id = KeyId("key_$char"),
                        type = KeyType.CHARACTER,
                        label = char.toString(),
                        commitText = char.toString(),
                        weight = 1.0f,
                        longPressVariants = LOWER_VARIANTS[char] ?: emptyList(),
                        flickSymbol = ALPHA_FLICK_SYMBOLS[char]
                    )
                }
            )
        )

        // Row 2: A S D F G H J K L (offset by half key pitch ~17dp)
        rows.add(
            RowDefinition(
                leadingInsetDp = 17.0f,
                trailingInsetDp = 17.0f,
                keys = "asdfghjkl".map { char ->
                    KeyDefinition(
                        id = KeyId("key_$char"),
                        type = KeyType.CHARACTER,
                        label = char.toString(),
                        commitText = char.toString(),
                        weight = 1.0f,
                        longPressVariants = LOWER_VARIANTS[char] ?: emptyList()
                    )
                }
            )
        )

        // Row 3: Shift(1.50f) Z X C V B N M Backspace(1.50f) - Optically centered
        rows.add(
            RowDefinition(
                leadingInsetDp = 0f,
                trailingInsetDp = 0f,
                keys = buildList {
                    add(
                        KeyDefinition(
                            id = KeyId("key_shift"),
                            type = KeyType.SHIFT,
                            label = "⇧",
                            weight = 1.50f,
                            isModifier = true
                        )
                    )
                    "zxcvbnm".forEach { char ->
                        add(
                            KeyDefinition(
                                id = KeyId("key_$char"),
                                type = KeyType.CHARACTER,
                                label = char.toString(),
                                commitText = char.toString(),
                                weight = 1.0f,
                                longPressVariants = LOWER_VARIANTS[char] ?: emptyList()
                            )
                        )
                    }
                    add(
                        KeyDefinition(
                            id = KeyId("key_backspace"),
                            type = KeyType.BACKSPACE,
                            label = "⌫",
                            weight = 1.50f,
                            isModifier = true
                        )
                    )
                }
            )
        )

        // Row 4: Bottom row (?123 | Lang | Comma | Space | Period | Enter)
        rows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options))

        return LayerDefinition(LayerType.ALPHA_LOWER, rows)
    }

    private fun createAlphaUpperLayer(options: LayoutOptions): LayerDefinition {
        val rows = mutableListOf<RowDefinition>()

        if (options.effectiveShowNumberRow) {
            rows.add(createNumberRow())
        }

        val row1 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = "QWERTYUIOP".map { char ->
                KeyDefinition(
                    id = KeyId("key_${char.lowercase()}"),
                    type = KeyType.CHARACTER,
                    label = char.toString(),
                    commitText = char.toString(),
                    weight = 1.0f,
                    longPressVariants = UPPER_VARIANTS[char] ?: emptyList(),
                    flickSymbol = ALPHA_FLICK_SYMBOLS[char.lowercaseChar()]
                )
            }
        )
        rows.add(row1)

        val row2 = RowDefinition(
            leadingInsetDp = 17.0f,
            trailingInsetDp = 17.0f,
            keys = "ASDFGHJKL".map { char ->
                KeyDefinition(
                    id = KeyId("key_${char.lowercase()}"),
                    type = KeyType.CHARACTER,
                    label = char.toString(),
                    commitText = char.toString(),
                    weight = 1.0f,
                    longPressVariants = UPPER_VARIANTS[char] ?: emptyList()
                )
            }
        )
        rows.add(row2)

        val row3 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = buildList {
                add(
                    KeyDefinition(
                        id = KeyId("key_shift"),
                        type = KeyType.SHIFT,
                        label = "⇪",
                        weight = 1.50f,
                        isModifier = true
                    )
                )
                "ZXCVBNM".forEach { char ->
                    add(
                        KeyDefinition(
                            id = KeyId("key_${char.lowercase()}"),
                            type = KeyType.CHARACTER,
                            label = char.toString(),
                            commitText = char.toString(),
                            weight = 1.0f,
                            longPressVariants = UPPER_VARIANTS[char] ?: emptyList()
                        )
                    )
                }
                add(
                    KeyDefinition(
                        id = KeyId("key_backspace"),
                        type = KeyType.BACKSPACE,
                        label = "⌫",
                        weight = 1.50f,
                        isModifier = true
                    )
                )
            }
        )
        rows.add(row3)

        rows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options))

        return LayerDefinition(LayerType.ALPHA_UPPER, rows)
    }

    private fun createSymbols1Layer(options: LayoutOptions): LayerDefinition {
        val rows = mutableListOf<RowDefinition>()

        val row1 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = "1234567890".map { char ->
                KeyDefinition(
                    id = KeyId("key_$char"),
                    type = KeyType.CHARACTER,
                    label = char.toString(),
                    commitText = char.toString(),
                    weight = 1.0f
                )
            }
        )
        rows.add(row1)

        val row2 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/").mapIndexed { index, symbol ->
                KeyDefinition(
                    id = KeyId("key_sym1_$index"),
                    type = KeyType.CHARACTER,
                    label = symbol,
                    commitText = symbol,
                    weight = 1.0f
                )
            }
        )
        rows.add(row2)

        val row3 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = buildList {
                add(
                    KeyDefinition(
                        id = KeyId("key_alt_symbol_switch"),
                        type = KeyType.ALT_SYMBOL_SWITCH,
                        label = "=\\<",
                        weight = 1.50f,
                        isModifier = true
                    )
                )
                listOf("*", "\"", "'", ":", ";", "!", "?").mapIndexed { index, symbol ->
                    KeyDefinition(
                        id = KeyId("key_sym1_row3_$index"),
                        type = KeyType.CHARACTER,
                        label = symbol,
                        commitText = symbol,
                        weight = 1.0f
                    )
                }.forEach { add(it) }
                add(
                    KeyDefinition(
                        id = KeyId("key_backspace"),
                        type = KeyType.BACKSPACE,
                        label = "⌫",
                        weight = 1.50f,
                        isModifier = true
                    )
                )
            }
        )
        rows.add(row3)

        rows.add(createBottomRow("ABC", KeyType.SYMBOL_SWITCH, options))

        return LayerDefinition(LayerType.SYMBOLS_1, rows)
    }

    private fun createSymbols2Layer(options: LayoutOptions): LayerDefinition {
        val rows = mutableListOf<RowDefinition>()

        val row1 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆").mapIndexed { index, symbol ->
                KeyDefinition(
                    id = KeyId("key_sym2_row1_$index"),
                    type = KeyType.CHARACTER,
                    label = symbol,
                    commitText = symbol,
                    weight = 1.0f
                )
            }
        )
        rows.add(row1)

        val row2 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\").mapIndexed { index, symbol ->
                KeyDefinition(
                    id = KeyId("key_sym2_row2_$index"),
                    type = KeyType.CHARACTER,
                    label = symbol,
                    commitText = symbol,
                    weight = 1.0f
                )
            }
        )
        rows.add(row2)

        val row3 = RowDefinition(
            leadingInsetDp = 0f,
            trailingInsetDp = 0f,
            keys = buildList {
                add(
                    KeyDefinition(
                        id = KeyId("key_alt_symbol_switch"),
                        type = KeyType.ALT_SYMBOL_SWITCH,
                        label = "?123",
                        weight = 1.50f,
                        isModifier = true
                    )
                )
                listOf("%", "©", "®", "™", "✓", "[", "]").mapIndexed { index, symbol ->
                    KeyDefinition(
                        id = KeyId("key_sym2_row3_$index"),
                        type = KeyType.CHARACTER,
                        label = symbol,
                        commitText = symbol,
                        weight = 1.0f
                    )
                }.forEach { add(it) }
                add(
                    KeyDefinition(
                        id = KeyId("key_backspace"),
                        type = KeyType.BACKSPACE,
                        label = "⌫",
                        weight = 1.50f,
                        isModifier = true
                    )
                )
            }
        )
        rows.add(row3)

        rows.add(createBottomRow("ABC", KeyType.SYMBOL_SWITCH, options))

        return LayerDefinition(LayerType.SYMBOLS_2, rows)
    }
}
