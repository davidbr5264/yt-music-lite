package com.example.ytmlite.ui

import com.example.ytmlite.data.Settings
import java.util.Locale

internal fun formatTime(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

internal fun formatSubtitle(artist: String, durationSeconds: Long): String =
    if (durationSeconds <= 0) artist else "$artist \u2022 ${formatTime(durationSeconds)}"

internal fun sleepLabel(minutes: Int): String = when (minutes) {
    Settings.SLEEP_OFF -> "Sleep: off"
    Settings.END_OF_SONG -> "Sleep: end of song"
    else -> "Sleep: $minutes min"
}

internal val SLEEP_OPTIONS = listOf(Settings.SLEEP_OFF, 15, 30, 45, 60, Settings.END_OF_SONG)
