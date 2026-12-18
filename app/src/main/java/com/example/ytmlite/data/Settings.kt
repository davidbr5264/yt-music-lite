package com.example.ytmlite.data

import android.content.Context
import android.content.SharedPreferences
import com.example.ytmlite.player.AudioQuality

class Settings(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences("ytm_settings", Context.MODE_PRIVATE)

    var quality: AudioQuality
        get() = AudioQuality.fromName(prefs.getString("audio_quality", null))
        set(value) = prefs.edit().putString("audio_quality", value.name).apply()

    var offlineSaved: Boolean
        get() = prefs.getBoolean("offline_saved", false)
        set(value) = prefs.edit().putBoolean("offline_saved", value).apply()

    var autoplay: Boolean
        get() = prefs.getBoolean("autoplay", false)
        set(value) = prefs.edit().putBoolean("autoplay", value).apply()

    var autoClearCache: Boolean
        get() = prefs.getBoolean("auto_clear_cache", true)
        set(value) = prefs.edit().putBoolean("auto_clear_cache", value).apply()

    var skipVideos: Boolean
        get() = prefs.getBoolean("skip_videos", false)
        set(value) = prefs.edit().putBoolean("skip_videos", value).apply()

    var repeatMode: Int
        get() = prefs.getInt("repeat_mode", 0)
        set(value) = prefs.edit().putInt("repeat_mode", value).apply()

    /** Sleep timer: minutes from now, [END_OF_SONG], or [SLEEP_OFF]. */
    var sleepMinutes: Int
        get() = prefs.getInt(KEY_SLEEP, SLEEP_OFF)
        set(value) = prefs.edit().putInt(KEY_SLEEP, value).apply()

    /** The caller must keep a strong reference to [listener]. */
    fun observe(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun stopObserving(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    companion object {
        const val KEY_QUALITY = "audio_quality"
        const val KEY_SLEEP = "sleep_minutes"
        const val KEY_AUTOPLAY = "autoplay"
        const val SLEEP_OFF = 0
        const val END_OF_SONG = -1
    }
}
