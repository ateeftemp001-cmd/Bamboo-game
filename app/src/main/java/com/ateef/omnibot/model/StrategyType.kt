package com.ateef.omnibot.model

enum class StrategyType(
    val id: String,
    val title: String,
    val subtitle: String,
) {
    STICK_BRIDGE(
        id = "stick_bridge",
        title = "Day 1: Stick Bridge",
        subtitle = "Scans 58%–66% horizontal strip for dark left pillar edge & gold double-score target, then holds proportional duration.",
    ),
    UNIVERSAL_COLOR_TRIGGER(
        id = "universal_color_trigger",
        title = "Universal Color Trigger",
        subtitle = "Scans central arena for high-saturation beacon targets and dispatches precision tap triggers.",
    );

    companion object {
        fun fromId(id: String?): StrategyType =
            entries.firstOrNull { it.id == id } ?: STICK_BRIDGE
    }
}
