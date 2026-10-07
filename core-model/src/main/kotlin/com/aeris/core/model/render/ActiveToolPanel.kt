package com.aeris.core.model.render

import kotlinx.serialization.Serializable

@Serializable
enum class ActiveToolPanel {
    NONE,
    EMOJI,
    CLIPBOARD,
    TEXT_EDITING,
    THEME_QUICK_SWITCH,
    QUICK_SETTINGS,
    MORE
}
