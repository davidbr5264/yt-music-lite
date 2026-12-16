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

    /** The caller must keep a strong reference to [listener]. */
    fun observe(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun stopObserving(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
}
