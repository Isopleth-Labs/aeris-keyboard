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
        val geometry = getGeometry(presetId, options.geometryProfile)
        val layers = when (presetId) {
            LayoutPresetId.HINDI_DEFAULT,
            LayoutPresetId.HINDI_INSCRIPT,
            LayoutPresetId.HINDI_ENHANCED_INSCRIPT -> createHindiEnhancedInScriptLayers(options)
            LayoutPresetId.HINDI_KRUTIDEV_UNICODE -> createHindiKrutiDevUnicodeLayers(options)
            LayoutPresetId.HINDI_REMINGTON -> createHindiRemingtonLayers(options)
            LayoutPresetId.HINDI_TRANSLITERATION -> createHindiTransliterationLayers(options)
            LayoutPresetId.HINDI_PHONETIC,
            LayoutPresetId.HINDI_PHONETIC_ITRANS -> createHindiPhoneticLayers(options)
            else -> {
                val spaceLabel = when (options.activeLanguageTag) {
                    "hi-IN" -> "हिन्दी"
                    "mr-IN" -> "मराठी"
                    "gu-IN" -> "ગુજરાતી"
                    "pa-IN" -> "ਪੰਜਾਬੀ"
                    else -> "English (US)"
                }
                mapOf(
                    LayerType.ALPHA_LOWER to createAlphaLowerLayer(options, spaceLabel = spaceLabel),
                    LayerType.ALPHA_UPPER to createAlphaUpperLayer(options, spaceLabel = spaceLabel),
                    LayerType.SYMBOLS_1 to createSymbols1Layer(options, spaceLabel = spaceLabel),
                    LayerType.SYMBOLS_2 to createSymbols2Layer(options, spaceLabel = spaceLabel)
                )
            }
        }
        return LayoutDefinition(
            presetId = presetId,
            name = presetId.displayName,
            geometry = geometry,
            layers = layers
        )
    }

    fun getGeometry(
        presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT,
        profile: com.aeris.core.model.layout.GeometryProfile = com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE
    ): KeyGeometry {
        return when (profile) {
            com.aeris.core.model.layout.GeometryProfile.G0_CURRENT -> KeyGeometry(
                keyHeightDp = 44.67f,
                horizontalGapDp = 6.0f,
                verticalGapDp = 9.0f,
                outerHorizontalPaddingDp = 1.35f,
                outerVerticalPaddingDp = 0.0f,
                cornerRadiusDp = 10.0f,
                keyShape = KeyShape.SOFT_RECT,
                profile = com.aeris.core.model.layout.GeometryProfile.G0_CURRENT
            )
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> KeyGeometry(
                keyHeightDp = 52.0f,
                horizontalGapDp = 3.0f,
                verticalGapDp = 5.5f,
                outerHorizontalPaddingDp = 1.35f,
                outerVerticalPaddingDp = 0.0f,
                cornerRadiusDp = 8.0f,
                keyShape = KeyShape.SOFT_RECT,
                profile = com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE
            )
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> KeyGeometry(
                keyHeightDp = 52.0f,
                horizontalGapDp = 3.0f,
                verticalGapDp = 5.5f,
                outerHorizontalPaddingDp = 1.35f,
                outerVerticalPaddingDp = 0.0f,
                cornerRadiusDp = 8.0f,
                keyShape = KeyShape.SOFT_RECT,
                profile = com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE
            )
        }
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
            heightRatio = 0.8665f,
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
        options: LayoutOptions,
        spaceLabel: String = "English (US)",
        periodLabel: String = "."
    ): RowDefinition {
        val hasEmoji = options.showEmojiKey && !options.isEmailContext && !options.isUriContext
        val hasGlobe = options.showLanguageSwitchKey && !options.isEmailContext && !options.isUriContext
        val commaChar = when {
            options.isEmailContext -> "@"
            options.isUriContext -> "/"
            else -> ","
        }
        val showCommaSlot = options.showCommaKey || options.isEmailContext || options.isUriContext

        // Calibrated bottom row key weights based on geometryProfile
        val symWeight = when (options.geometryProfile) {
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> if (hasEmoji || hasGlobe) 1.35f else 1.45f
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> if (hasEmoji || hasGlobe) 1.25f else 1.40f
            com.aeris.core.model.layout.GeometryProfile.G0_CURRENT -> when {
                hasEmoji && hasGlobe -> 1.35f
                hasEmoji || hasGlobe -> 1.50f
                else -> 1.50f
            }
        }
        val extraWeight = when (options.geometryProfile) {
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> 1.10f
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> 0.95f
            com.aeris.core.model.layout.GeometryProfile.G0_CURRENT -> when {
                hasEmoji && hasGlobe -> 0.85f
                hasEmoji || hasGlobe -> 1.00f
                else -> 1.00f
            }
        }
        val langWeight = extraWeight
        val emojiWeight = extraWeight
        val commaWeight = extraWeight
        val periodWeight = when (options.geometryProfile) {
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> 1.05f
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> 0.95f
            com.aeris.core.model.layout.GeometryProfile.G0_CURRENT -> 1.00f
        }
        val enterWeight = when (options.geometryProfile) {
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> 1.40f
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> 1.45f
            com.aeris.core.model.layout.GeometryProfile.G0_CURRENT -> 1.50f
        }

        val fixedWeights = symWeight +
            (if (hasGlobe) langWeight else 0f) +
            (if (showCommaSlot) commaWeight else 0f) +
            (if (hasEmoji) emojiWeight else 0f) +
            (if (options.showPeriodKey) periodWeight else 0f) +
            enterWeight

        val spaceWeight = (10.0f - fixedWeights).coerceAtLeast(3.5f)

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

        // 2. Language Switch (Quiet Text Tag - eliminates duplicate globe competition)
        if (hasGlobe) {
            val variants = options.enabledLanguageTags.ifEmpty { listOf("en-US", "hi-IN") }
            val langLabel = when (options.activeLanguageTag) {
                "hi-IN" -> "HI"
                "mr-IN" -> "MR"
                "gu-IN" -> "GU"
                "pa-IN" -> "PA"
                else -> "EN"
            }
            keys.add(
                KeyDefinition(
                    id = KeyId("key_globe"),
                    type = KeyType.LANGUAGE_SWITCH,
                    label = langLabel,
                    secondaryLabel = options.activeLanguageTag,
                    weight = langWeight,
                    longPressVariants = variants,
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
                    flickSymbol = if (commaChar == ",") "?" else null,
                    isModifier = true
                )
            )
        }

        // 4. Emoji Key (😊)
        if (hasEmoji) {
            keys.add(
                KeyDefinition(
                    id = KeyId("key_emoji"),
                    type = KeyType.ACTION_EMOJI,
                    label = "😊",
                    weight = emojiWeight,
                    isModifier = true
                )
            )
        }

        val effectiveSpaceLabel = if (spaceLabel == "English (US)" || spaceLabel == "हिन्दी") {
            when (options.activeLanguageTag) {
                "hi-IN" -> "हिन्दी"
                "mr-IN" -> "मराठी"
                "gu-IN" -> "ગુજરાતી"
                "pa-IN" -> "ਪੰਜਾਬੀ"
                else -> "English (US)"
            }
        } else {
            spaceLabel
        }

        // 5. Space
        keys.add(
            KeyDefinition(
                id = KeyId("key_space"),
                type = KeyType.SPACE,
                label = effectiveSpaceLabel,
                commitText = " ",
                weight = spaceWeight
            )
        )

        // 6. Period / Danda
        if (options.showPeriodKey) {
            keys.add(
                KeyDefinition(
                    id = KeyId("key_period"),
                    type = KeyType.CHARACTER,
                    label = periodLabel,
                    commitText = periodLabel,
                    weight = periodWeight,
                    longPressVariants = if (periodLabel == ".") listOf("!", "?", ",", "-", "@") else listOf(".", "!", "?", "॥"),
                    flickSymbol = if (periodLabel == ".") "!" else null,
                    isModifier = true
                )
            )
        }

        // 7. Enter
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

        val bottomHeightRatio = if (options.effectiveShowNumberRow) 0.9410f else 0.8983f
        return RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, heightRatio = bottomHeightRatio, keys = keys)
    }

    private fun createAlphaLowerLayer(options: LayoutOptions, spaceLabel: String = "English (US)"): LayerDefinition {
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
                        flickSymbol = ALPHA_FLICK_SYMBOLS[char],
                        secondaryLabel = if (!options.effectiveShowNumberRow) ALPHA_FLICK_SYMBOLS[char] else null
                    )
                }
            )
        )

        // Row 2: A S D F G H J K L (offset by half key pitch = 17.4dp)
        rows.add(
            RowDefinition(
                leadingInsetDp = 17.4f,
                trailingInsetDp = 17.4f,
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
        rows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = spaceLabel))

        return LayerDefinition(LayerType.ALPHA_LOWER, rows)
    }

    private fun createAlphaUpperLayer(options: LayoutOptions, spaceLabel: String = "English (US)"): LayerDefinition {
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
                    flickSymbol = ALPHA_FLICK_SYMBOLS[char.lowercaseChar()],
                    secondaryLabel = if (!options.effectiveShowNumberRow) ALPHA_FLICK_SYMBOLS[char.lowercaseChar()] else null
                )
            }
        )
        rows.add(row1)

        val row2 = RowDefinition(
            leadingInsetDp = 17.4f,
            trailingInsetDp = 17.4f,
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

        rows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = spaceLabel))

        return LayerDefinition(LayerType.ALPHA_UPPER, rows)
    }

    private fun createSymbols1Layer(options: LayoutOptions, spaceLabel: String = "English (US)"): LayerDefinition {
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

        rows.add(createBottomRow("ABC", KeyType.SYMBOL_SWITCH, options, spaceLabel = spaceLabel))

        return LayerDefinition(LayerType.SYMBOLS_1, rows)
    }

    private fun createSymbols2Layer(options: LayoutOptions, spaceLabel: String = "English (US)"): LayerDefinition {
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

        rows.add(createBottomRow("ABC", KeyType.SYMBOL_SWITCH, options, spaceLabel = spaceLabel))

        return LayerDefinition(LayerType.SYMBOLS_2, rows)
    }

    private fun createHindiPhoneticLayers(options: LayoutOptions): Map<LayerType, LayerDefinition> {
        val spaceLabel = "हिन्दी (Phonetic)"
        return mapOf(
            LayerType.ALPHA_LOWER to createAlphaLowerLayer(options, spaceLabel = spaceLabel),
            LayerType.ALPHA_UPPER to createAlphaUpperLayer(options, spaceLabel = spaceLabel),
            LayerType.SYMBOLS_1 to createSymbols1Layer(options, spaceLabel = spaceLabel),
            LayerType.SYMBOLS_2 to createSymbols2Layer(options, spaceLabel = spaceLabel)
        )
    }

    private fun createHindiTransliterationLayers(options: LayoutOptions): Map<LayerType, LayerDefinition> {
        val spaceLabel = "हिन्दी"
        return mapOf(
            LayerType.ALPHA_LOWER to createAlphaLowerLayer(options, spaceLabel = spaceLabel),
            LayerType.ALPHA_UPPER to createAlphaUpperLayer(options, spaceLabel = spaceLabel),
            LayerType.SYMBOLS_1 to createSymbols1Layer(options, spaceLabel = spaceLabel),
            LayerType.SYMBOLS_2 to createSymbols2Layer(options, spaceLabel = spaceLabel)
        )
    }

    private fun createHindiEnhancedInScriptLayers(options: LayoutOptions): Map<LayerType, LayerDefinition> {
        val lowerRows = mutableListOf<RowDefinition>()
        if (options.effectiveShowNumberRow) {
            lowerRows.add(createNumberRow())
        }

        // Row 1 (Lower): ौ  ै  ा  ी  ू  ब  ह  ग  द  ज  ड
        val lowerRow1Keys = listOf(
            KeyDefinition(KeyId("hi_low_r1_0"), KeyType.CHARACTER, label = "◌ौ", commitText = "\u094C", weight = 0.91f, longPressVariants = listOf("औ")),
            KeyDefinition(KeyId("hi_low_r1_1"), KeyType.CHARACTER, label = "◌ै", commitText = "\u0948", weight = 0.91f, longPressVariants = listOf("ऐ")),
            KeyDefinition(KeyId("hi_low_r1_2"), KeyType.CHARACTER, label = "◌ा", commitText = "\u093E", weight = 0.91f, longPressVariants = listOf("आ", "ॉ", "ॅ")),
            KeyDefinition(KeyId("hi_low_r1_3"), KeyType.CHARACTER, label = "◌ी", commitText = "\u0940", weight = 0.91f, longPressVariants = listOf("ई")),
            KeyDefinition(KeyId("hi_low_r1_4"), KeyType.CHARACTER, label = "◌ू", commitText = "\u0942", weight = 0.91f, longPressVariants = listOf("ऊ")),
            KeyDefinition(KeyId("hi_low_r1_5"), KeyType.CHARACTER, label = "ब", commitText = "\u092C", weight = 0.91f, longPressVariants = listOf("भ")),
            KeyDefinition(KeyId("hi_low_r1_6"), KeyType.CHARACTER, label = "ह", commitText = "\u0939", weight = 0.91f, longPressVariants = listOf("ः")),
            KeyDefinition(KeyId("hi_low_r1_7"), KeyType.CHARACTER, label = "ग", commitText = "\u0917", weight = 0.91f, longPressVariants = listOf("घ", "ग़")),
            KeyDefinition(KeyId("hi_low_r1_8"), KeyType.CHARACTER, label = "द", commitText = "\u0926", weight = 0.91f, longPressVariants = listOf("ध")),
            KeyDefinition(KeyId("hi_low_r1_9"), KeyType.CHARACTER, label = "ज", commitText = "\u091C", weight = 0.91f, longPressVariants = listOf("झ", "ज़", "ज्ञ")),
            KeyDefinition(KeyId("hi_low_r1_10"), KeyType.CHARACTER, label = "ड", commitText = "\u0921", weight = 0.91f, longPressVariants = listOf("ड़", "ढ", "ढ़"))
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow1Keys))

        // Row 2 (Lower): ो  े  ्  ि  ु  प  र  क  त  च  ट
        val lowerRow2Keys = listOf(
            KeyDefinition(KeyId("hi_low_r2_0"), KeyType.CHARACTER, label = "◌ो", commitText = "\u094B", weight = 0.91f, longPressVariants = listOf("ओ")),
            KeyDefinition(KeyId("hi_low_r2_1"), KeyType.CHARACTER, label = "◌े", commitText = "\u0947", weight = 0.91f, longPressVariants = listOf("ए")),
            KeyDefinition(KeyId("hi_low_r2_2"), KeyType.CHARACTER, label = "◌्", commitText = "\u094D", weight = 0.91f, longPressVariants = listOf("\u200C", "\u200D")), // Virama with ZWNJ/ZWJ in advanced long press
            KeyDefinition(KeyId("hi_low_r2_3"), KeyType.CHARACTER, label = "◌ि", commitText = "\u093F", weight = 0.91f, longPressVariants = listOf("इ")),
            KeyDefinition(KeyId("hi_low_r2_4"), KeyType.CHARACTER, label = "◌ु", commitText = "\u0941", weight = 0.91f, longPressVariants = listOf("उ")),
            KeyDefinition(KeyId("hi_low_r2_5"), KeyType.CHARACTER, label = "प", commitText = "\u092A", weight = 0.91f, longPressVariants = listOf("फ", "फ़")),
            KeyDefinition(KeyId("hi_low_r2_6"), KeyType.CHARACTER, label = "र", commitText = "\u0930", weight = 0.91f, longPressVariants = listOf("ऱ", "ऋ")),
            KeyDefinition(KeyId("hi_low_r2_7"), KeyType.CHARACTER, label = "क", commitText = "\u0915", weight = 0.91f, longPressVariants = listOf("ख", "क़", "ख़", "क्ष")),
            KeyDefinition(KeyId("hi_low_r2_8"), KeyType.CHARACTER, label = "त", commitText = "\u0924", weight = 0.91f, longPressVariants = listOf("थ", "त्र")),
            KeyDefinition(KeyId("hi_low_r2_9"), KeyType.CHARACTER, label = "च", commitText = "\u091A", weight = 0.91f, longPressVariants = listOf("छ")),
            KeyDefinition(KeyId("hi_low_r2_10"), KeyType.CHARACTER, label = "ट", commitText = "\u091F", weight = 0.91f, longPressVariants = listOf("ठ"))
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow2Keys))

        // Row 3 (Lower): Shift(1.25f)  ं  म  न  व  ल  स  य  श  ़  Backspace(1.25f)
        val lowerRow3Keys = listOf(
            KeyDefinition(KeyId("key_shift"), KeyType.SHIFT, label = "⇧", weight = 1.25f, isModifier = true),
            KeyDefinition(KeyId("hi_low_r3_0"), KeyType.CHARACTER, label = "◌ं", commitText = "\u0902", weight = 1.0f, longPressVariants = listOf("ँ")),
            KeyDefinition(KeyId("hi_low_r3_1"), KeyType.CHARACTER, label = "म", commitText = "\u092E", weight = 1.0f),
            KeyDefinition(KeyId("hi_low_r3_2"), KeyType.CHARACTER, label = "न", commitText = "\u0928", weight = 1.0f, longPressVariants = listOf("ण", "ऩ")),
            KeyDefinition(KeyId("hi_low_r3_3"), KeyType.CHARACTER, label = "व", commitText = "\u0935", weight = 1.0f),
            KeyDefinition(KeyId("hi_low_r3_4"), KeyType.CHARACTER, label = "ल", commitText = "\u0932", weight = 1.0f, longPressVariants = listOf("ळ")),
            KeyDefinition(KeyId("hi_low_r3_5"), KeyType.CHARACTER, label = "स", commitText = "\u0938", weight = 1.0f),
            KeyDefinition(KeyId("hi_low_r3_6"), KeyType.CHARACTER, label = "य", commitText = "\u092F", weight = 1.0f, longPressVariants = listOf("य़")),
            KeyDefinition(KeyId("hi_low_r3_7"), KeyType.CHARACTER, label = "श", commitText = "\u0936", weight = 1.0f, longPressVariants = listOf("ष")),
            KeyDefinition(KeyId("hi_low_r3_8"), KeyType.CHARACTER, label = "◌़", commitText = "\u093C", weight = 1.0f), // Nukta directly accessible
            KeyDefinition(KeyId("key_backspace"), KeyType.BACKSPACE, label = "⌫", weight = 1.25f, isModifier = true)
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow3Keys))
        lowerRows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = "हिन्दी", periodLabel = "।"))

        // --- UPPER (SHIFTED) LAYER ---
        val upperRows = mutableListOf<RowDefinition>()
        if (options.effectiveShowNumberRow) {
            upperRows.add(
                RowDefinition(
                    leadingInsetDp = 0f,
                    trailingInsetDp = 0f,
                    heightRatio = 0.88f,
                    keys = listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०").mapIndexed { index, char ->
                        KeyDefinition(
                            id = KeyId("hi_num_$index"),
                            type = KeyType.CHARACTER,
                            label = char,
                            commitText = char,
                            weight = 1.0f
                        )
                    }
                )
            )
        }

        // Row 1 (Upper): औ  ऐ  आ  ई  ऊ  भ  ङ  घ  ध  झ  ढ
        val upperRow1Keys = listOf(
            KeyDefinition(KeyId("hi_up_r1_0"), KeyType.CHARACTER, label = "औ", commitText = "\u0914", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_1"), KeyType.CHARACTER, label = "ऐ", commitText = "\u0910", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_2"), KeyType.CHARACTER, label = "आ", commitText = "\u0906", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_3"), KeyType.CHARACTER, label = "ई", commitText = "\u0908", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_4"), KeyType.CHARACTER, label = "ऊ", commitText = "\u090A", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_5"), KeyType.CHARACTER, label = "भ", commitText = "\u092D", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_6"), KeyType.CHARACTER, label = "ङ", commitText = "\u0919", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_7"), KeyType.CHARACTER, label = "घ", commitText = "\u0918", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_8"), KeyType.CHARACTER, label = "ध", commitText = "\u0927", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_9"), KeyType.CHARACTER, label = "झ", commitText = "\u091D", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r1_10"), KeyType.CHARACTER, label = "ढ", commitText = "\u0922", weight = 0.91f, longPressVariants = listOf("ढ़"))
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow1Keys))

        // Row 2 (Upper): ओ  ए  अ  इ  उ  फ  ऱ  ख  थ  छ  ठ
        val upperRow2Keys = listOf(
            KeyDefinition(KeyId("hi_up_r2_0"), KeyType.CHARACTER, label = "ओ", commitText = "\u0913", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_1"), KeyType.CHARACTER, label = "ए", commitText = "\u090F", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_2"), KeyType.CHARACTER, label = "अ", commitText = "\u0905", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_3"), KeyType.CHARACTER, label = "इ", commitText = "\u0907", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_4"), KeyType.CHARACTER, label = "उ", commitText = "\u0909", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_5"), KeyType.CHARACTER, label = "फ", commitText = "\u092B", weight = 0.91f, longPressVariants = listOf("फ़")),
            KeyDefinition(KeyId("hi_up_r2_6"), KeyType.CHARACTER, label = "ऱ", commitText = "\u0931", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_7"), KeyType.CHARACTER, label = "ख", commitText = "\u0916", weight = 0.91f, longPressVariants = listOf("ख़")),
            KeyDefinition(KeyId("hi_up_r2_8"), KeyType.CHARACTER, label = "थ", commitText = "\u0925", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_9"), KeyType.CHARACTER, label = "छ", commitText = "\u091B", weight = 0.91f),
            KeyDefinition(KeyId("hi_up_r2_10"), KeyType.CHARACTER, label = "ठ", commitText = "\u0920", weight = 0.91f)
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow2Keys))

        // Row 3 (Upper): Shift(1.25f)  ँ  ः  ण  ऋ  ष  ज्ञ  त्र  क्ष  श्र  Backspace(1.25f)
        val upperRow3Keys = listOf(
            KeyDefinition(KeyId("key_shift"), KeyType.SHIFT, label = "⇪", weight = 1.25f, isModifier = true),
            KeyDefinition(KeyId("hi_up_r3_0"), KeyType.CHARACTER, label = "◌ँ", commitText = "\u0901", weight = 0.95f),
            KeyDefinition(KeyId("hi_up_r3_1"), KeyType.CHARACTER, label = "◌ः", commitText = "\u0903", weight = 0.95f),
            KeyDefinition(KeyId("hi_up_r3_2"), KeyType.CHARACTER, label = "ण", commitText = "\u0923", weight = 0.95f),
            KeyDefinition(KeyId("hi_up_r3_3"), KeyType.CHARACTER, label = "ऋ", commitText = "\u090B", weight = 0.95f), // Standard vocalic r \u090B
            KeyDefinition(KeyId("hi_up_r3_4"), KeyType.CHARACTER, label = "ष", commitText = "\u0937", weight = 0.95f),
            KeyDefinition(KeyId("hi_up_r3_5"), KeyType.CHARACTER, label = "ज्ञ", commitText = "\u091C\u094D\u091E", weight = 1.0f), // Canonical sequence ज + ् + ञ
            KeyDefinition(KeyId("hi_up_r3_6"), KeyType.CHARACTER, label = "त्र", commitText = "\u0924\u094D\u0930", weight = 1.0f), // Canonical sequence त + ् + र
            KeyDefinition(KeyId("hi_up_r3_7"), KeyType.CHARACTER, label = "क्ष", commitText = "\u0915\u094D\u0937", weight = 1.0f), // Canonical sequence क + ् + ष
            KeyDefinition(KeyId("hi_up_r3_8"), KeyType.CHARACTER, label = "श्र", commitText = "\u0936\u094D\u0930", weight = 1.0f), // Canonical sequence श + ् + र
            KeyDefinition(KeyId("key_backspace"), KeyType.BACKSPACE, label = "⌫", weight = 1.25f, isModifier = true)
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow3Keys))
        upperRows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = "हिन्दी", periodLabel = "॥"))

        return mapOf(
            LayerType.ALPHA_LOWER to LayerDefinition(LayerType.ALPHA_LOWER, lowerRows),
            LayerType.ALPHA_UPPER to LayerDefinition(LayerType.ALPHA_UPPER, upperRows),
            LayerType.SYMBOLS_1 to createSymbols1Layer(options),
            LayerType.SYMBOLS_2 to createSymbols2Layer(options)
        )
    }

    private fun createHindiKrutiDevUnicodeLayers(options: LayoutOptions): Map<LayerType, LayerDefinition> {
        val lowerRows = mutableListOf<RowDefinition>()
        if (options.effectiveShowNumberRow) {
            lowerRows.add(createNumberRow())
        }

        // Row 1 (Lower): ु  ू  म  त  ज  ल  न  प  व  च  ख्
        val lowerRow1Keys = listOf(
            KeyDefinition(KeyId("hi_kd_low_r1_0"), KeyType.CHARACTER, label = "◌ु", commitText = "\u0941", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_low_r1_1"), KeyType.CHARACTER, label = "◌ू", commitText = "\u0942", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_low_r1_2"), KeyType.CHARACTER, label = "म", commitText = "\u092E", weight = 0.91f, longPressVariants = listOf("म्")),
            KeyDefinition(KeyId("hi_kd_low_r1_3"), KeyType.CHARACTER, label = "त", commitText = "\u0924", weight = 0.91f, longPressVariants = listOf("त्", "त्र")),
            KeyDefinition(KeyId("hi_kd_low_r1_4"), KeyType.CHARACTER, label = "ज", commitText = "\u091C", weight = 0.91f, longPressVariants = listOf("ज्", "ज़", "ज्ञ")),
            KeyDefinition(KeyId("hi_kd_low_r1_5"), KeyType.CHARACTER, label = "ल", commitText = "\u0932", weight = 0.91f, longPressVariants = listOf("ल्")),
            KeyDefinition(KeyId("hi_kd_low_r1_6"), KeyType.CHARACTER, label = "न", commitText = "\u0928", weight = 0.91f, longPressVariants = listOf("न्")),
            KeyDefinition(KeyId("hi_kd_low_r1_7"), KeyType.CHARACTER, label = "प", commitText = "\u092A", weight = 0.91f, longPressVariants = listOf("प्", "फ", "फ़")),
            KeyDefinition(KeyId("hi_kd_low_r1_8"), KeyType.CHARACTER, label = "व", commitText = "\u0935", weight = 0.91f, longPressVariants = listOf("व्")),
            KeyDefinition(KeyId("hi_kd_low_r1_9"), KeyType.CHARACTER, label = "च", commitText = "\u091A", weight = 0.91f, longPressVariants = listOf("च्")),
            KeyDefinition(KeyId("hi_kd_low_r1_10"), KeyType.CHARACTER, label = "ख्", commitText = "\u0916\u094D", weight = 0.91f, longPressVariants = listOf("ख", "ख़"))
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow1Keys))

        // Row 2 (Lower): ं  े  क  ि  ह  ी  र  ा  स  य  श्
        val lowerRow2Keys = listOf(
            KeyDefinition(KeyId("hi_kd_low_r2_0"), KeyType.CHARACTER, label = "◌ं", commitText = "\u0902", weight = 0.91f, longPressVariants = listOf("ँ")),
            KeyDefinition(KeyId("hi_kd_low_r2_1"), KeyType.CHARACTER, label = "◌े", commitText = "\u0947", weight = 0.91f, longPressVariants = listOf("ै")),
            KeyDefinition(KeyId("hi_kd_low_r2_2"), KeyType.CHARACTER, label = "क", commitText = "\u0915", weight = 0.91f, longPressVariants = listOf("क्", "क़", "क्ष")),
            KeyDefinition(KeyId("hi_kd_low_r2_3"), KeyType.CHARACTER, label = "◌ि", commitText = "\u093F", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_low_r2_4"), KeyType.CHARACTER, label = "ह", commitText = "\u0939", weight = 0.91f, longPressVariants = listOf("ः")),
            KeyDefinition(KeyId("hi_kd_low_r2_5"), KeyType.CHARACTER, label = "◌ी", commitText = "\u0940", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_low_r2_6"), KeyType.CHARACTER, label = "र", commitText = "\u0930", weight = 0.91f, longPressVariants = listOf("ऋ", "रु", "रू")),
            KeyDefinition(KeyId("hi_kd_low_r2_7"), KeyType.CHARACTER, label = "◌ा", commitText = "\u093E", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_low_r2_8"), KeyType.CHARACTER, label = "स", commitText = "\u0938", weight = 0.91f, longPressVariants = listOf("स्")),
            KeyDefinition(KeyId("hi_kd_low_r2_9"), KeyType.CHARACTER, label = "य", commitText = "\u092F", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_low_r2_10"), KeyType.CHARACTER, label = "श्", commitText = "\u0936\u094D", weight = 0.91f, longPressVariants = listOf("श", "श्र"))
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow2Keys))

        // Row 3 (Lower): Shift(1.25f)  ्र  ग  ब  अ  इ  द  उ  ए  ण्  ध्  Backspace(1.25f)
        val lowerRow3Keys = listOf(
            KeyDefinition(KeyId("key_shift"), KeyType.SHIFT, label = "⇧", weight = 1.25f, isModifier = true),
            KeyDefinition(KeyId("hi_kd_low_r3_0"), KeyType.CHARACTER, label = "◌्र", commitText = "\u094D\u0930", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_low_r3_1"), KeyType.CHARACTER, label = "ग", commitText = "\u0917", weight = 1.0f, longPressVariants = listOf("ग्", "ग़")),
            KeyDefinition(KeyId("hi_kd_low_r3_2"), KeyType.CHARACTER, label = "ब", commitText = "\u092C", weight = 1.0f, longPressVariants = listOf("ब्")),
            KeyDefinition(KeyId("hi_kd_low_r3_3"), KeyType.CHARACTER, label = "अ", commitText = "\u0905", weight = 1.0f, longPressVariants = listOf("आ", "ओ", "औ")),
            KeyDefinition(KeyId("hi_kd_low_r3_4"), KeyType.CHARACTER, label = "इ", commitText = "\u0907", weight = 1.0f, longPressVariants = listOf("ई")),
            KeyDefinition(KeyId("hi_kd_low_r3_5"), KeyType.CHARACTER, label = "द", commitText = "\u0926", weight = 1.0f, longPressVariants = listOf("द्ध", "द्व")),
            KeyDefinition(KeyId("hi_kd_low_r3_6"), KeyType.CHARACTER, label = "उ", commitText = "\u0909", weight = 1.0f, longPressVariants = listOf("ऊ")),
            KeyDefinition(KeyId("hi_kd_low_r3_7"), KeyType.CHARACTER, label = "ए", commitText = "\u090F", weight = 1.0f, longPressVariants = listOf("ऐ")),
            KeyDefinition(KeyId("hi_kd_low_r3_8"), KeyType.CHARACTER, label = "ण्", commitText = "\u0923\u094D", weight = 1.0f, longPressVariants = listOf("ण")),
            KeyDefinition(KeyId("hi_kd_low_r3_9"), KeyType.CHARACTER, label = "ध्", commitText = "\u0927\u094D", weight = 1.0f, longPressVariants = listOf("ध")),
            KeyDefinition(KeyId("key_backspace"), KeyType.BACKSPACE, label = "⌫", weight = 1.25f, isModifier = true)
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow3Keys))
        lowerRows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = "हिन्दी (KrutiDev)", periodLabel = "।"))

        // --- UPPER (SHIFTED) LAYER ---
        val upperRows = mutableListOf<RowDefinition>()
        if (options.effectiveShowNumberRow) {
            upperRows.add(
                RowDefinition(
                    leadingInsetDp = 0f,
                    trailingInsetDp = 0f,
                    heightRatio = 0.88f,
                    keys = listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०").mapIndexed { index, char ->
                        KeyDefinition(
                            id = KeyId("hi_kd_num_$index"),
                            type = KeyType.CHARACTER,
                            label = char,
                            commitText = char,
                            weight = 1.0f
                        )
                    }
                )
            )
        }

        // Row 1 (Upper): फ  ॅ  म्  त्  ज्  ल्  न्  प्  व्  च्  क्ष्
        val upperRow1Keys = listOf(
            KeyDefinition(KeyId("hi_kd_up_r1_0"), KeyType.CHARACTER, label = "फ", commitText = "\u092B", weight = 0.91f, longPressVariants = listOf("फ़")),
            KeyDefinition(KeyId("hi_kd_up_r1_1"), KeyType.CHARACTER, label = "◌ॅ", commitText = "\u0945", weight = 0.91f, longPressVariants = listOf("ॉ")),
            KeyDefinition(KeyId("hi_kd_up_r1_2"), KeyType.CHARACTER, label = "म्", commitText = "\u092E\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_3"), KeyType.CHARACTER, label = "त्", commitText = "\u0924\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_4"), KeyType.CHARACTER, label = "ज्", commitText = "\u091C\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_5"), KeyType.CHARACTER, label = "ल्", commitText = "\u0932\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_6"), KeyType.CHARACTER, label = "न्", commitText = "\u0928\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_7"), KeyType.CHARACTER, label = "प्", commitText = "\u092A\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_8"), KeyType.CHARACTER, label = "व्", commitText = "\u0935\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_9"), KeyType.CHARACTER, label = "च्", commitText = "\u091A\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r1_10"), KeyType.CHARACTER, label = "क्ष्", commitText = "\u0915\u094D\u0937\u094D", weight = 0.91f, longPressVariants = listOf("क्ष"))
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow1Keys))

        // Row 2 (Upper): ँ  ै  क्  थ्  भ्  भ  श्र  ज्ञ  स्  रू  ष्
        val upperRow2Keys = listOf(
            KeyDefinition(KeyId("hi_kd_up_r2_0"), KeyType.CHARACTER, label = "◌ँ", commitText = "\u0901", weight = 0.91f, longPressVariants = listOf("।")),
            KeyDefinition(KeyId("hi_kd_up_r2_1"), KeyType.CHARACTER, label = "◌ै", commitText = "\u0948", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_2"), KeyType.CHARACTER, label = "क्", commitText = "\u0915\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_3"), KeyType.CHARACTER, label = "थ्", commitText = "\u0925\u094D", weight = 0.91f, longPressVariants = listOf("थ")),
            KeyDefinition(KeyId("hi_kd_up_r2_4"), KeyType.CHARACTER, label = "भ्", commitText = "\u092D\u094D", weight = 0.91f, longPressVariants = listOf("ळ")),
            KeyDefinition(KeyId("hi_kd_up_r2_5"), KeyType.CHARACTER, label = "भ", commitText = "\u092D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_6"), KeyType.CHARACTER, label = "श्र", commitText = "\u0936\u094D\u0930", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_7"), KeyType.CHARACTER, label = "ज्ञ", commitText = "\u091C\u094D\u091E", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_8"), KeyType.CHARACTER, label = "स्", commitText = "\u0938\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_9"), KeyType.CHARACTER, label = "रू", commitText = "\u0930\u0942", weight = 0.91f),
            KeyDefinition(KeyId("hi_kd_up_r2_10"), KeyType.CHARACTER, label = "ष्", commitText = "\u0937\u094D", weight = 0.91f, longPressVariants = listOf("ष"))
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow2Keys))

        // Row 3 (Upper): Shift(1.25f)  र्  ग्  ब्  ट  ठ  छ  ड  ढ  झ  घ्  Backspace(1.25f)
        val upperRow3Keys = listOf(
            KeyDefinition(KeyId("key_shift"), KeyType.SHIFT, label = "⇪", weight = 1.25f, isModifier = true),
            KeyDefinition(KeyId("hi_kd_up_r3_0"), KeyType.CHARACTER, label = "र्", commitText = "\u0930\u094D", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_1"), KeyType.CHARACTER, label = "ग्", commitText = "\u0917\u094D", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_2"), KeyType.CHARACTER, label = "ब्", commitText = "\u092C\u094D", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_3"), KeyType.CHARACTER, label = "ट", commitText = "\u091F", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_4"), KeyType.CHARACTER, label = "ठ", commitText = "\u0920", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_5"), KeyType.CHARACTER, label = "छ", commitText = "\u091B", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_6"), KeyType.CHARACTER, label = "ड", commitText = "\u0921", weight = 1.0f, longPressVariants = listOf("ड़")),
            KeyDefinition(KeyId("hi_kd_up_r3_7"), KeyType.CHARACTER, label = "ढ", commitText = "\u0922", weight = 1.0f, longPressVariants = listOf("ढ़")),
            KeyDefinition(KeyId("hi_kd_up_r3_8"), KeyType.CHARACTER, label = "झ", commitText = "\u091D", weight = 1.0f),
            KeyDefinition(KeyId("hi_kd_up_r3_9"), KeyType.CHARACTER, label = "घ्", commitText = "\u0918\u094D", weight = 1.0f, longPressVariants = listOf("घ")),
            KeyDefinition(KeyId("key_backspace"), KeyType.BACKSPACE, label = "⌫", weight = 1.25f, isModifier = true)
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow3Keys))
        upperRows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = "हिन्दी (KrutiDev)", periodLabel = "॥"))

        return mapOf(
            LayerType.ALPHA_LOWER to LayerDefinition(LayerType.ALPHA_LOWER, lowerRows),
            LayerType.ALPHA_UPPER to LayerDefinition(LayerType.ALPHA_UPPER, upperRows),
            LayerType.SYMBOLS_1 to createSymbols1Layer(options),
            LayerType.SYMBOLS_2 to createSymbols2Layer(options)
        )
    }

    private fun createHindiRemingtonLayers(options: LayoutOptions): Map<LayerType, LayerDefinition> {
        val lowerRows = mutableListOf<RowDefinition>()
        if (options.effectiveShowNumberRow) {
            lowerRows.add(createNumberRow())
        }

        // Row 1 (Lower): ु  ू  म  त  ज  ल  न  प  व  च  ख्
        val lowerRow1Keys = listOf(
            KeyDefinition(KeyId("hi_rem_low_r1_0"), KeyType.CHARACTER, label = "◌ु", commitText = "\u0941", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_low_r1_1"), KeyType.CHARACTER, label = "◌ू", commitText = "\u0942", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_low_r1_2"), KeyType.CHARACTER, label = "म", commitText = "\u092E", weight = 0.91f, longPressVariants = listOf("म्")),
            KeyDefinition(KeyId("hi_rem_low_r1_3"), KeyType.CHARACTER, label = "त", commitText = "\u0924", weight = 0.91f, longPressVariants = listOf("त्", "त्र")),
            KeyDefinition(KeyId("hi_rem_low_r1_4"), KeyType.CHARACTER, label = "ज", commitText = "\u091C", weight = 0.91f, longPressVariants = listOf("ज्", "ज़", "ज्ञ")),
            KeyDefinition(KeyId("hi_rem_low_r1_5"), KeyType.CHARACTER, label = "ल", commitText = "\u0932", weight = 0.91f, longPressVariants = listOf("ल्")),
            KeyDefinition(KeyId("hi_rem_low_r1_6"), KeyType.CHARACTER, label = "न", commitText = "\u0928", weight = 0.91f, longPressVariants = listOf("न्")),
            KeyDefinition(KeyId("hi_rem_low_r1_7"), KeyType.CHARACTER, label = "प", commitText = "\u092A", weight = 0.91f, longPressVariants = listOf("प्", "फ", "फ़")),
            KeyDefinition(KeyId("hi_rem_low_r1_8"), KeyType.CHARACTER, label = "व", commitText = "\u0935", weight = 0.91f, longPressVariants = listOf("व्")),
            KeyDefinition(KeyId("hi_rem_low_r1_9"), KeyType.CHARACTER, label = "च", commitText = "\u091A", weight = 0.91f, longPressVariants = listOf("च्")),
            KeyDefinition(KeyId("hi_rem_low_r1_10"), KeyType.CHARACTER, label = "ख्", commitText = "\u0916\u094D", weight = 0.91f, longPressVariants = listOf("ख", "ख़"))
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow1Keys))

        // Row 2 (Lower): ं  े  क  ि  ह  ी  र  ा  स  य  श्
        val lowerRow2Keys = listOf(
            KeyDefinition(KeyId("hi_rem_low_r2_0"), KeyType.CHARACTER, label = "◌ं", commitText = "\u0902", weight = 0.91f, longPressVariants = listOf("ँ")),
            KeyDefinition(KeyId("hi_rem_low_r2_1"), KeyType.CHARACTER, label = "◌े", commitText = "\u0947", weight = 0.91f, longPressVariants = listOf("ै")),
            KeyDefinition(KeyId("hi_rem_low_r2_2"), KeyType.CHARACTER, label = "क", commitText = "\u0915", weight = 0.91f, longPressVariants = listOf("क्", "क़", "क्ष")),
            KeyDefinition(KeyId("hi_rem_low_r2_3"), KeyType.CHARACTER, label = "◌ि", commitText = "\u093F", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_low_r2_4"), KeyType.CHARACTER, label = "ह", commitText = "\u0939", weight = 0.91f, longPressVariants = listOf("ः")),
            KeyDefinition(KeyId("hi_rem_low_r2_5"), KeyType.CHARACTER, label = "◌ी", commitText = "\u0940", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_low_r2_6"), KeyType.CHARACTER, label = "र", commitText = "\u0930", weight = 0.91f, longPressVariants = listOf("ऋ", "रु", "रू")),
            KeyDefinition(KeyId("hi_rem_low_r2_7"), KeyType.CHARACTER, label = "◌ा", commitText = "\u093E", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_low_r2_8"), KeyType.CHARACTER, label = "स", commitText = "\u0938", weight = 0.91f, longPressVariants = listOf("स्")),
            KeyDefinition(KeyId("hi_rem_low_r2_9"), KeyType.CHARACTER, label = "य", commitText = "\u092F", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_low_r2_10"), KeyType.CHARACTER, label = "श्", commitText = "\u0936\u094D", weight = 0.91f, longPressVariants = listOf("श", "श्र"))
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow2Keys))

        // Row 3 (Lower): Shift(1.25f)  ्र  ग  ब  अ  इ  द  उ  ए  ण्  ध्  Backspace(1.25f)
        val lowerRow3Keys = listOf(
            KeyDefinition(KeyId("key_shift"), KeyType.SHIFT, label = "⇧", weight = 1.25f, isModifier = true),
            KeyDefinition(KeyId("hi_rem_low_r3_0"), KeyType.CHARACTER, label = "◌्र", commitText = "\u094D\u0930", weight = 1.0f),
            KeyDefinition(KeyId("hi_rem_low_r3_1"), KeyType.CHARACTER, label = "ग", commitText = "\u0917", weight = 1.0f, longPressVariants = listOf("ग्", "ग़")),
            KeyDefinition(KeyId("hi_rem_low_r3_2"), KeyType.CHARACTER, label = "ब", commitText = "\u092C", weight = 1.0f, longPressVariants = listOf("ब्")),
            KeyDefinition(KeyId("hi_rem_low_r3_3"), KeyType.CHARACTER, label = "अ", commitText = "\u0905", weight = 1.0f, longPressVariants = listOf("आ", "ओ", "औ")),
            KeyDefinition(KeyId("hi_rem_low_r3_4"), KeyType.CHARACTER, label = "इ", commitText = "\u0907", weight = 1.0f, longPressVariants = listOf("ई")),
            KeyDefinition(KeyId("hi_rem_low_r3_5"), KeyType.CHARACTER, label = "द", commitText = "\u0926", weight = 1.0f, longPressVariants = listOf("द्ध", "द्व", "द्य")),
            KeyDefinition(KeyId("hi_rem_low_r3_6"), KeyType.CHARACTER, label = "उ", commitText = "\u0909", weight = 1.0f, longPressVariants = listOf("ऊ")),
            KeyDefinition(KeyId("hi_rem_low_r3_7"), KeyType.CHARACTER, label = "ए", commitText = "\u090F", weight = 1.0f, longPressVariants = listOf("ऐ")),
            KeyDefinition(KeyId("hi_rem_low_r3_8"), KeyType.CHARACTER, label = "ण्", commitText = "\u0923\u094D", weight = 1.0f, longPressVariants = listOf("ण")),
            KeyDefinition(KeyId("hi_rem_low_r3_9"), KeyType.CHARACTER, label = "ध्", commitText = "\u0927\u094D", weight = 1.0f, longPressVariants = listOf("ध")),
            KeyDefinition(KeyId("key_backspace"), KeyType.BACKSPACE, label = "⌫", weight = 1.25f, isModifier = true)
        )
        lowerRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = lowerRow3Keys))
        lowerRows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = "हिन्दी (Remington)", periodLabel = "।"))

        // --- UPPER (SHIFTED) LAYER ---
        val upperRows = mutableListOf<RowDefinition>()
        if (options.effectiveShowNumberRow) {
            upperRows.add(
                RowDefinition(
                    leadingInsetDp = 0f,
                    trailingInsetDp = 0f,
                    heightRatio = 0.88f,
                    keys = listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०").mapIndexed { index, char ->
                        KeyDefinition(
                            id = KeyId("hi_rem_num_$index"),
                            type = KeyType.CHARACTER,
                            label = char,
                            commitText = char,
                            weight = 1.0f,
                            longPressVariants = when (index) {
                                7 -> listOf("द्ध") // 8 -> द्ध
                                8 -> listOf("त्र") // 9 -> त्र
                                2 -> listOf("ः")   // 3 -> ः
                                else -> emptyList()
                            }
                        )
                    }
                )
            )
        }

        // Row 1 (Upper): फ  ॅ  म्  त्  ज्  ल्  न्  प्  व्  च्  क्ष्
        val upperRow1Keys = listOf(
            KeyDefinition(KeyId("hi_rem_up_r1_0"), KeyType.CHARACTER, label = "फ", commitText = "\u092B", weight = 0.91f, longPressVariants = listOf("फ्", "फ़")),
            KeyDefinition(KeyId("hi_rem_up_r1_1"), KeyType.CHARACTER, label = "◌ॅ", commitText = "\u0945", weight = 0.91f, longPressVariants = listOf("ॉ")),
            KeyDefinition(KeyId("hi_rem_up_r1_2"), KeyType.CHARACTER, label = "म्", commitText = "\u092E\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_3"), KeyType.CHARACTER, label = "त्", commitText = "\u0924\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_4"), KeyType.CHARACTER, label = "ज्", commitText = "\u091C\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_5"), KeyType.CHARACTER, label = "ल्", commitText = "\u0932\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_6"), KeyType.CHARACTER, label = "न्", commitText = "\u0928\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_7"), KeyType.CHARACTER, label = "प्", commitText = "\u092A\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_8"), KeyType.CHARACTER, label = "व्", commitText = "\u0935\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_9"), KeyType.CHARACTER, label = "च्", commitText = "\u091A\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r1_10"), KeyType.CHARACTER, label = "क्ष्", commitText = "\u0915\u094D\u0937\u094D", weight = 0.91f, longPressVariants = listOf("क्ष"))
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow1Keys))

        // Row 2 (Upper): ◌ा  ै  क्  थ्  ळ  भ्  श्र  ज्ञ  स्  रू  ष्
        val upperRow2Keys = listOf(
            KeyDefinition(KeyId("hi_rem_up_r2_0"), KeyType.CHARACTER, label = "◌ा", commitText = "\u093E", weight = 0.91f, longPressVariants = listOf("ँ")),
            KeyDefinition(KeyId("hi_rem_up_r2_1"), KeyType.CHARACTER, label = "◌ै", commitText = "\u0948", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_2"), KeyType.CHARACTER, label = "क्", commitText = "\u0915\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_3"), KeyType.CHARACTER, label = "थ्", commitText = "\u0925\u094D", weight = 0.91f, longPressVariants = listOf("थ")),
            KeyDefinition(KeyId("hi_rem_up_r2_4"), KeyType.CHARACTER, label = "ळ", commitText = "\u0933", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_5"), KeyType.CHARACTER, label = "भ्", commitText = "\u092D\u094D", weight = 0.91f, longPressVariants = listOf("भ")),
            KeyDefinition(KeyId("hi_rem_up_r2_6"), KeyType.CHARACTER, label = "श्र", commitText = "\u0936\u094D\u0930", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_7"), KeyType.CHARACTER, label = "ज्ञ", commitText = "\u091C\u094D\u091E", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_8"), KeyType.CHARACTER, label = "स्", commitText = "\u0938\u094D", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_9"), KeyType.CHARACTER, label = "रू", commitText = "\u0930\u0942", weight = 0.91f),
            KeyDefinition(KeyId("hi_rem_up_r2_10"), KeyType.CHARACTER, label = "ष्", commitText = "\u0937\u094D", weight = 0.91f, longPressVariants = listOf("ष"))
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow2Keys))

        // Row 3 (Upper): ShiftLock(1.25f)  र्  ग्  ब्  ट  ठ  छ  ड  ढ  झ  घ्  Backspace(1.25f)
        val upperRow3Keys = listOf(
            KeyDefinition(KeyId("key_shift"), KeyType.SHIFT, label = "⇪", weight = 1.25f, isModifier = true),
            KeyDefinition(KeyId("hi_rem_up_r3_0"), KeyType.CHARACTER, label = "र्", commitText = "\u0930\u094D", weight = 1.0f),
            KeyDefinition(KeyId("hi_rem_up_r3_1"), KeyType.CHARACTER, label = "ग्", commitText = "\u0917\u094D", weight = 1.0f),
            KeyDefinition(KeyId("hi_rem_up_r3_2"), KeyType.CHARACTER, label = "ब्", commitText = "\u092C\u094D", weight = 1.0f),
            KeyDefinition(KeyId("hi_rem_up_r3_3"), KeyType.CHARACTER, label = "ट", commitText = "\u091F", weight = 1.0f, longPressVariants = listOf("ट्र", "ट्")),
            KeyDefinition(KeyId("hi_rem_up_r3_4"), KeyType.CHARACTER, label = "ठ", commitText = "\u0920", weight = 1.0f, longPressVariants = listOf("ठ्")),
            KeyDefinition(KeyId("hi_rem_up_r3_5"), KeyType.CHARACTER, label = "छ", commitText = "\u091B", weight = 1.0f),
            KeyDefinition(KeyId("hi_rem_up_r3_6"), KeyType.CHARACTER, label = "ड", commitText = "\u0921", weight = 1.0f, longPressVariants = listOf("ड़")),
            KeyDefinition(KeyId("hi_rem_up_r3_7"), KeyType.CHARACTER, label = "ढ", commitText = "\u0922", weight = 1.0f, longPressVariants = listOf("ढ़")),
            KeyDefinition(KeyId("hi_rem_up_r3_8"), KeyType.CHARACTER, label = "झ", commitText = "\u091D", weight = 1.0f),
            KeyDefinition(KeyId("hi_rem_up_r3_9"), KeyType.CHARACTER, label = "घ्", commitText = "\u0918\u094D", weight = 1.0f, longPressVariants = listOf("घ")),
            KeyDefinition(KeyId("key_backspace"), KeyType.BACKSPACE, label = "⌫", weight = 1.25f, isModifier = true)
        )
        upperRows.add(RowDefinition(leadingInsetDp = 0f, trailingInsetDp = 0f, keys = upperRow3Keys))
        upperRows.add(createBottomRow("?123", KeyType.SYMBOL_SWITCH, options, spaceLabel = "हिन्दी (Remington)", periodLabel = "॥"))

        return mapOf(
            LayerType.ALPHA_LOWER to LayerDefinition(LayerType.ALPHA_LOWER, lowerRows),
            LayerType.ALPHA_UPPER to LayerDefinition(LayerType.ALPHA_UPPER, upperRows),
            LayerType.SYMBOLS_1 to createSymbols1Layer(options),
            LayerType.SYMBOLS_2 to createSymbols2Layer(options)
        )
    }

    internal fun fixedKeybedHeight(options: LayoutOptions, rows: Int): Float {
        val geometry = getGeometry(profile = options.geometryProfile)
        return geometry.keyHeightDp * rows + geometry.verticalGapDp * (rows - 1) +
            geometry.outerVerticalPaddingDp * 2
    }

    fun createPhoneLayout(options: LayoutOptions = LayoutOptions(), imeAction: com.aeris.core.model.session.ImeAction = com.aeris.core.model.session.ImeAction.NONE): com.aeris.core.model.layout.CompiledLayout {
        val geometry = getGeometry()
        val rows = listOf(
            listOf(
                KeyDefinition(id = KeyId("phone_1"), label = "1", commitText = "1", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_2"), label = "2", secondaryLabel = "ABC", commitText = "2", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_3"), label = "3", secondaryLabel = "DEF", commitText = "3", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_backspace"), type = KeyType.BACKSPACE, label = "⌫", weight = 1.0f, isModifier = true)
            ),
            listOf(
                KeyDefinition(id = KeyId("phone_4"), label = "4", secondaryLabel = "GHI", commitText = "4", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_5"), label = "5", secondaryLabel = "JKL", commitText = "5", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_6"), label = "6", secondaryLabel = "MNO", commitText = "6", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_pause"), type = KeyType.CHARACTER, label = ",", secondaryLabel = "pause", commitText = ",", longPressVariants = listOf("pause", "wait"), weight = 1.0f, isModifier = true)
            ),
            listOf(
                KeyDefinition(id = KeyId("phone_7"), label = "7", secondaryLabel = "PQRS", commitText = "7", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_8"), label = "8", secondaryLabel = "TUV", commitText = "8", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_9"), label = "9", secondaryLabel = "WXYZ", commitText = "9", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_wait"), type = KeyType.CHARACTER, label = ";", secondaryLabel = "wait", commitText = ";", weight = 1.0f, isModifier = true)
            ),
            listOf(
                KeyDefinition(id = KeyId("phone_star"), type = KeyType.CHARACTER, label = "*", commitText = "*", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_0"), type = KeyType.CHARACTER, label = "0", secondaryLabel = "+", commitText = "0", longPressVariants = listOf("+"), weight = 1.0f),
                KeyDefinition(id = KeyId("phone_hash"), type = KeyType.CHARACTER, label = "#", commitText = "#", weight = 1.0f),
                KeyDefinition(id = KeyId("phone_action"), type = KeyType.ENTER, label = getActionLabel(imeAction), weight = 1.0f, isAction = true)
            )
        )
        return buildCompiledKeypad("phone_keypad", "Phone Keypad", rows, geometry, options)
    }

    fun createNumberLayout(
        options: LayoutOptions = LayoutOptions(),
        numericConfig: com.aeris.core.model.session.NumericConfig = com.aeris.core.model.session.NumericConfig(),
        imeAction: com.aeris.core.model.session.ImeAction = com.aeris.core.model.session.ImeAction.NONE
    ): com.aeris.core.model.layout.CompiledLayout {
        val geometry = getGeometry()
        val isSigned = numericConfig.isSigned
        val isDecimal = numericConfig.isDecimal
        val decimalSep = numericConfig.decimalSeparator

        val leftKeyRow4 = if (isSigned) {
            KeyDefinition(id = KeyId("num_minus"), type = KeyType.CHARACTER, label = "-", commitText = "-", weight = 1.0f)
        } else {
            KeyDefinition(id = KeyId("num_spacer_left"), type = KeyType.SPACER, label = "", commitText = "", weight = 1.0f)
        }

        val rightKeyRow4 = if (isDecimal) {
            KeyDefinition(id = KeyId("num_decimal"), type = KeyType.CHARACTER, label = decimalSep, commitText = decimalSep, weight = 1.0f)
        } else {
            KeyDefinition(id = KeyId("num_spacer_right"), type = KeyType.SPACER, label = "", commitText = "", weight = 1.0f)
        }

        val rows = listOf(
            listOf(
                KeyDefinition(id = KeyId("num_1"), label = "1", commitText = "1", weight = 1.0f),
                KeyDefinition(id = KeyId("num_2"), label = "2", commitText = "2", weight = 1.0f),
                KeyDefinition(id = KeyId("num_3"), label = "3", commitText = "3", weight = 1.0f),
                KeyDefinition(id = KeyId("num_backspace"), type = KeyType.BACKSPACE, label = "⌫", weight = 1.0f, isModifier = true)
            ),
            listOf(
                KeyDefinition(id = KeyId("num_4"), label = "4", commitText = "4", weight = 1.0f),
                KeyDefinition(id = KeyId("num_5"), label = "5", commitText = "5", weight = 1.0f),
                KeyDefinition(id = KeyId("num_6"), label = "6", commitText = "6", weight = 1.0f),
                KeyDefinition(id = KeyId("num_spacer_row2"), type = KeyType.SPACER, label = "", commitText = "", weight = 1.0f)
            ),
            listOf(
                KeyDefinition(id = KeyId("num_7"), label = "7", commitText = "7", weight = 1.0f),
                KeyDefinition(id = KeyId("num_8"), label = "8", commitText = "8", weight = 1.0f),
                KeyDefinition(id = KeyId("num_9"), label = "9", commitText = "9", weight = 1.0f),
                KeyDefinition(id = KeyId("num_spacer_row3"), type = KeyType.SPACER, label = "", commitText = "", weight = 1.0f)
            ),
            listOf(
                leftKeyRow4,
                KeyDefinition(id = KeyId("num_0"), label = "0", commitText = "0", weight = 1.0f),
                rightKeyRow4,
                KeyDefinition(id = KeyId("num_action"), type = KeyType.ENTER, label = getActionLabel(imeAction), weight = 1.0f, isAction = true)
            )
        )
        val nameSuffix = when {
            isSigned && isDecimal -> "Signed Decimal"
            isSigned -> "Signed"
            isDecimal -> "Decimal"
            else -> "Integer"
        }
        return buildCompiledKeypad("number_keypad", "Number Keypad ($nameSuffix)", rows, geometry, options)
    }

    private fun getActionLabel(action: com.aeris.core.model.session.ImeAction): String {
        return when (action) {
            com.aeris.core.model.session.ImeAction.DONE -> "✓"
            com.aeris.core.model.session.ImeAction.NEXT, com.aeris.core.model.session.ImeAction.GO -> "➔"
            com.aeris.core.model.session.ImeAction.SEARCH -> "🔍"
            com.aeris.core.model.session.ImeAction.SEND -> "✈"
            com.aeris.core.model.session.ImeAction.PREVIOUS -> "←"
            com.aeris.core.model.session.ImeAction.ENTER, com.aeris.core.model.session.ImeAction.NONE -> "↵"
        }
    }

    private fun buildCompiledKeypad(
        layoutId: String,
        layoutName: String,
        matrix: List<List<KeyDefinition>>,
        geometry: KeyGeometry,
        options: LayoutOptions
    ): com.aeris.core.model.layout.CompiledLayout {
        val virtualWidth = 1000f
        val virtualHeight = 508f
        val scale = virtualWidth / 360f

        val outerH = geometry.outerHorizontalPaddingDp * scale
        val outerV = geometry.outerVerticalPaddingDp * scale
        val hGap = geometry.horizontalGapDp * scale
        val vGap = geometry.verticalGapDp * scale

        val usableWidth = virtualWidth - (outerH * 2)
        val usableHeight = virtualHeight - (outerV * 2)
        val rowCount = matrix.size
        val rowHeight = (usableHeight - (vGap * (rowCount - 1))) / rowCount

        val compiledRows = mutableListOf<com.aeris.core.model.layout.CompiledRow>()
        var currentY = outerV

        for ((rowIndex, rowDef) in matrix.withIndex()) {
            val totalWeight = rowDef.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.1f)
            val availableRowWidth = usableWidth - (hGap * (rowDef.size - 1))
            var currentX = outerH
            val compiledKeys = mutableListOf<com.aeris.core.model.key.CompiledKey>()

            for (keyDef in rowDef) {
                val keyWidth = (keyDef.weight / totalWeight) * availableRowWidth
                val touchSlot = com.aeris.core.model.geometry.AerisRect(
                    left = currentX,
                    top = currentY,
                    right = currentX + keyWidth,
                    bottom = currentY + rowHeight
                )
                val visualBounds = com.aeris.core.model.geometry.AerisRect(
                    left = currentX + (hGap / 2f),
                    top = currentY + (vGap / 2f),
                    right = currentX + keyWidth - (hGap / 2f),
                    bottom = currentY + rowHeight - (vGap / 2f)
                )

                compiledKeys.add(
                    com.aeris.core.model.key.CompiledKey(
                        id = keyDef.id,
                        type = keyDef.type,
                        primaryLabel = keyDef.label,
                        secondaryLabel = keyDef.secondaryLabel,
                        commitText = keyDef.commitText ?: keyDef.label,
                        visualBounds = visualBounds,
                        touchBounds = touchSlot,
                        isModifier = keyDef.isModifier,
                        isAction = keyDef.isAction,
                        weight = keyDef.weight,
                        longPressVariants = keyDef.longPressVariants,
                        flickSymbol = keyDef.flickSymbol
                    )
                )
                currentX += keyWidth + hGap
            }

            compiledRows.add(
                com.aeris.core.model.layout.CompiledRow(
                    rowId = "row_$rowIndex",
                    bounds = com.aeris.core.model.geometry.AerisRect(0f, currentY, virtualWidth, currentY + rowHeight),
                    keys = compiledKeys
                )
            )
            currentY += rowHeight + vGap
        }

        return com.aeris.core.model.layout.CompiledLayout(
            id = layoutId,
            fixedKeypad = true,
            name = layoutName,
            localeTag = "en_US",
            bounds = com.aeris.core.model.geometry.AerisRect(0f, 0f, virtualWidth, virtualHeight),
            keybedHeightDp = fixedKeybedHeight(options, rowCount),
            rows = compiledRows
        )
    }
}
