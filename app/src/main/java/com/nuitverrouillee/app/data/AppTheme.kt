package com.nuitverrouillee.app.data

/**
 * Anciens thèmes nommés : conservés pour la migration des préférences et la teinte par défaut.
 * Le thème actif est désormais une teinte libre [NightSettings.themeHue] (0–359°).
 */
enum class AppTheme(val label: String, val hue: Int) {
    BLUE("Bleu", 216),
    RED("Rouge", 0),
    GREEN("Vert", 146),
    AMBER("Ambre", 40),
    VIOLET("Violet", 258),
    ORANGE("Orange", 26);

    companion object {
        val DEFAULT_HUE: Int = BLUE.hue

        fun fromName(value: String?): AppTheme =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: BLUE
    }
}
