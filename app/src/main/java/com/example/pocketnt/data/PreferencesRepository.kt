package com.example.pocketnt.data

import android.content.Context
import android.content.SharedPreferences

data class DisplaySettings(
    val scalePercent: Int = 0,          // 0 = Auto, else 100..300
    val renderResScale: Int = 100,      // 100 = Native, 75, 50, 35, 25, 0 = Custom
    val customWidth: Int = 1280,
    val customHeight: Int = 720,
    val smoothZoom: Boolean = true,
    val stretch: Boolean = false,
    val pinchZoom: Boolean = true,
    val stayClearOfCutouts: Boolean = true,
    val orientationMode: Int = 0,       // 0 = Landscape, 1 = Portrait, 2 = Sensor
    val shapeIndex: Int = 0,            // 0 = Screen, 1 = 16:9, 2 = 16:10, 3 = 4:3
    val themeMode: Int = 0,             // 0 = Auto, 1 = Light, 2 = Dark
    val typingHeightPercent: Int = 0,   // 0 = Pan, 20..100 = Fit
    val externalAuto: Boolean = false,
    val externalFill: Boolean = false
) {
    companion object {
        val SCALE_PRESETS = listOf(0, 100, 125, 150, 175, 200, 225, 250, 300)
        val RES_PRESETS = listOf(100, 75, 50, 35, 25, 0)
        val SHAPES = listOf(0 to 0, 16 to 9, 16 to 10, 4 to 3)
        const val MIN_SCALE = 100
        const val MAX_SCALE = 300
    }
}

class PreferencesRepository(private val ctx: Context) {
    private val prefs: SharedPreferences = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    var windowsLanguage: String?
        get() = prefs.getString("windows language", null)
        set(value) = prefs.edit().putString("windows language", value).apply()

    var windowsVersion: String
        get() = prefs.getString("windows version", WindowsImage.VERSION) ?: WindowsImage.VERSION
        set(value) = prefs.edit().putString("windows version", value).apply()

    var termsAccepted: Boolean
        get() = prefs.getBoolean("terms accepted", false)
        set(value) = prefs.edit().putBoolean("terms accepted", value).apply()

    var setupStep: Int
        get() = prefs.getInt("setup step", -1)
        set(value) = prefs.edit().putInt("setup step", value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep the screen on", false)
        set(value) = prefs.edit().putBoolean("keep the screen on", value).apply()

    var gpuDisabledByUser: Boolean
        get() = prefs.getBoolean("gpu off", false)
        set(value) = prefs.edit().putBoolean("gpu off", value).apply()

    var mouseMode: Boolean
        get() = prefs.getBoolean("mouse mode", false)
        set(value) = prefs.edit().putBoolean("mouse mode", value).apply()

    var mouseCapture: Boolean
        get() = prefs.getBoolean("mouse capture", false)
        set(value) = prefs.edit().putBoolean("mouse capture", value).apply()

    var keyboardButtonShown: Boolean
        get() = prefs.getBoolean("keyboard button", false)
        set(value) = prefs.edit().putBoolean("keyboard button", value).apply()

    var backOpensKeyboard: Boolean
        get() = prefs.getBoolean("back opens keyboard", false)
        set(value) = prefs.edit().putBoolean("back opens keyboard", value).apply()

    var screenKeysVisible: Boolean
        get() = prefs.getBoolean("screen keys visible", false)
        set(value) = prefs.edit().putBoolean("screen keys visible", value).apply()

    var mouseDockVisible: Boolean
        get() = prefs.getBoolean("mouse dock visible", false)
        set(value) = prefs.edit().putBoolean("mouse dock visible", value).apply()

    var pointerSizePercent: Int
        get() = prefs.getInt("pointer size", 100)
        set(value) = prefs.edit().putInt("pointer size", value).apply()

    var autoCheckUpdates: Boolean
        get() = prefs.getBoolean("look for updates", true)
        set(value) = prefs.edit().putBoolean("look for updates", value).apply()

    var latestKnownVersion: String?
        get() = prefs.getString("latest version", null)
        set(value) = prefs.edit().putString("latest version", value).apply()

    var lastUpdateCheckMillis: Long
        get() = prefs.getLong("looked for updates", 0L)
        set(value) = prefs.edit().putLong("looked for updates", value).apply()

    var skippedUpdateVersion: String?
        get() = prefs.getString("skipped update", null)
        set(value) = prefs.edit().putString("skipped update", value).apply()

    var starGiven: Boolean
        get() = prefs.getBoolean("star given", false)
        set(value) = prefs.edit().putBoolean("star given", value).apply()

    var starCardClosed: Boolean
        get() = prefs.getBoolean("star card closed", false)
        set(value) = prefs.edit().putBoolean("star card closed", value).apply()

    var desktopsSeenCount: Int
        get() = prefs.getInt("desktops seen", 0)
        set(value) = prefs.edit().putInt("desktops seen", value).apply()

    var preferBuiltInKeyboard: Boolean
        get() = prefs.getBoolean("prefer built in keyboard", false)
        set(value) = prefs.edit().putBoolean("prefer built in keyboard", value).apply()

    var portraitSoftKeyboard: Boolean
        get() = prefs.getBoolean("portrait soft keyboard", false)
        set(value) = prefs.edit().putBoolean("portrait soft keyboard", value).apply()

    var startIconListed: Boolean
        get() = prefs.getBoolean("start icon listed", false)
        set(value) = prefs.edit().putBoolean("start icon listed", value).apply()

    var setupStory: String
        get() = prefs.getString("setup story", "") ?: ""
        set(value) = prefs.edit().putString("setup story", value).apply()

    fun loadDisplaySettings(): DisplaySettings {
        val orientation = prefs.getInt("lies", if (prefs.getBoolean("turns", false)) 2 else 0)
        return DisplaySettings(
            scalePercent = prefs.getInt("display_scale", 0),
            renderResScale = prefs.getInt("res_scale", 100),
            customWidth = prefs.getInt("res_w", 1280),
            customHeight = prefs.getInt("res_h", 720),
            smoothZoom = prefs.getBoolean("smooth_zoom", true),
            stretch = prefs.getBoolean("display_stretch", false),
            pinchZoom = prefs.getBoolean("display_zoom", true),
            stayClearOfCutouts = prefs.getBoolean("stay clear", true),
            orientationMode = orientation,
            shapeIndex = prefs.getInt("display_shape", 0).coerceIn(0, DisplaySettings.SHAPES.lastIndex),
            themeMode = prefs.getInt("theme", 0).coerceIn(0, 2),
            typingHeightPercent = prefs.getInt("typing height", 0),
            externalAuto = prefs.getBoolean("external_auto", false),
            externalFill = prefs.getBoolean("external_fill", false)
        )
    }

    fun saveDisplaySettings(s: DisplaySettings) {
        prefs.edit()
            .putInt("display_scale", s.scalePercent)
            .putInt("res_scale", s.renderResScale)
            .putInt("res_w", s.customWidth.coerceIn(320, 4096))
            .putInt("res_h", s.customHeight.coerceIn(240, 4096))
            .putBoolean("smooth_zoom", s.smoothZoom)
            .putBoolean("display_stretch", s.stretch)
            .putBoolean("display_zoom", s.pinchZoom)
            .putBoolean("stay clear", s.stayClearOfCutouts)
            .putInt("lies", s.orientationMode)
            .putInt("display_shape", s.shapeIndex)
            .putInt("theme", s.themeMode)
            .putInt("typing height", s.typingHeightPercent)
            .putBoolean("external_auto", s.externalAuto)
            .putBoolean("external_fill", s.externalFill)
            .apply()
    }

    fun loadFeatureStates(): Map<String, Boolean> {
        return WindowsFeatures.ALL.associate { f ->
            f.id to prefs.getBoolean("feature ${f.id}", f.defaultEnabled)
        }
    }

    fun saveFeatureStates(states: Map<String, Boolean>) {
        val editor = prefs.edit()
        WindowsFeatures.ALL.forEach { f ->
            editor.putBoolean("feature ${f.id}", states[f.id] ?: f.defaultEnabled)
        }
        editor.apply()
    }
}
