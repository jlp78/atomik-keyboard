package io.github.atomik.keyboard

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("atomik", Context.MODE_PRIVATE)

    /** SharedPreferences holds listeners weakly; the caller must keep a reference. */
    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.registerOnSharedPreferenceChangeListener(l)

    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.unregisterOnSharedPreferenceChangeListener(l)

    var strokeEnabled: Boolean
        get() = sp.getBoolean("stroke_enabled", true)
        set(v) = sp.edit().putBoolean("stroke_enabled", v).apply()

    var suggestions: Boolean
        get() = sp.getBoolean("suggestions", true)
        set(v) = sp.edit().putBoolean("suggestions", v).apply()

    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = sp.edit().putBoolean("haptics", v).apply()

    var showTrail: Boolean
        get() = sp.getBoolean("show_trail", true)
        set(v) = sp.edit().putBoolean("show_trail", v).apply()

    var doubleSpacePeriod: Boolean
        get() = sp.getBoolean("double_space_period", true)
        set(v) = sp.edit().putBoolean("double_space_period", v).apply()

    /** Use the full 13-column myKbd layout when the screen is at least 600dp wide. */
    var fullLayoutOnWide: Boolean
        get() = sp.getBoolean("full_layout_on_wide", true)
        set(v) = sp.edit().putBoolean("full_layout_on_wide", v).apply()

    var learnWords: Boolean
        get() = sp.getBoolean("learn_words", true)
        set(v) = sp.edit().putBoolean("learn_words", v).apply()

    /** Keyboard size as a fraction of the largest size that fits the screen width. */
    var heightScale: Float
        get() = sp.getFloat("height_scale", 1f).coerceIn(0.6f, 1f)
        set(v) = sp.edit().putFloat("height_scale", v).apply()
}
