package com.example.barcodeverifier.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ScanQuality(val label: String, val width: Int, val height: Int) {
    STANDARD("Standard (1080p)", 1920, 1080),
    HIGH("High (1440p)", 2560, 1440),
    MAX("Max (up to 4K)", 3840, 2160)
}

data class SettingsState(
    val bySerial: Boolean = true,
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val showLabels: Boolean = false,
    val debug: Boolean = false,
    val scanQuality: ScanQuality = ScanQuality.STANDARD,
    val allFormats: Boolean = true
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        SettingsState(
            bySerial = prefs.getBoolean("bySerial", true),
            sound = prefs.getBoolean("sound", true),
            haptics = prefs.getBoolean("haptics", true),
            showLabels = prefs.getBoolean("showLabels", false),
            debug = prefs.getBoolean("debug", false),
            scanQuality = runCatching {
                ScanQuality.valueOf(prefs.getString("scanQualityBaseline", ScanQuality.STANDARD.name)!!)
            }.getOrDefault(ScanQuality.HIGH),
            allFormats = prefs.getBoolean("allFormatsBaseline", true)
        )
    )
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    fun update(transform: (SettingsState) -> SettingsState) {
        val s = transform(_state.value)
        _state.value = s
        prefs.edit()
            .putBoolean("bySerial", s.bySerial).putBoolean("sound", s.sound)
            .putBoolean("haptics", s.haptics).putBoolean("showLabels", s.showLabels)
            .putBoolean("debug", s.debug)
            .putString("scanQualityBaseline", s.scanQuality.name)
            .putBoolean("allFormatsBaseline", s.allFormats).apply()
    }
}
