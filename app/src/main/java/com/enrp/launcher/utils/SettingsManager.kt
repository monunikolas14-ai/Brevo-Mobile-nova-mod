package com.enrp.launcher.utils

import android.content.Context
import java.io.File
import java.io.IOException

class SettingsManager(context: Context) {

    private val settings = mutableMapOf<String, MutableMap<String, String>>()
    private val filePath = "${context.getExternalFilesDir(null)}/SAMP/settings.ini"

    init {
        loadSettings()
    }

    private fun loadSettings() {
        val file = File(filePath)
        if (!file.exists()) {
            generateDefaultSettings(file)
            return
        }

        try {
            file.forEachLine { line ->
                val trimmedLine = line.trim()

                when {
                    trimmedLine.startsWith("[") && trimmedLine.endsWith("]") -> {
                        val section = trimmedLine.substring(1, trimmedLine.length - 1)
                        settings[section] = mutableMapOf()
                    }
                    trimmedLine.isNotEmpty() -> {
                        val parts = trimmedLine.split("=", limit = 2)
                        if (parts.size == 2) {
                            val key = parts[0].trim()
                            val value = parts[1].trim()
                            val currentSection = settings.keys.lastOrNull()
                            if (currentSection != null) {
                                settings[currentSection]?.put(key, value)
                            }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            e.printStackTrace()
            // ENRP FIX: retry only if the broken file could really be removed (was an endless recursion)
            if (file.delete()) generateDefaultSettings(file)
        }
    }

    fun resetSettings() {
        val file = File(filePath)
        if (file.exists()) {
            file.delete()
        }
        generateDefaultSettings(file)
    }

    private fun generateDefaultSettings(file: File) {
        try {
            file.parentFile?.mkdirs()
            file.createNewFile()
            file.writeText(DEFAULT_SETTINGS.trimIndent() + "\n")   // ENRP FIX: no leading spaces in the .ini
            if (file.length() > 0) loadSettings()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    fun getValue(section: String, key: String): String? {
        return settings[section]?.get(key)
    }

    fun setValue(section: String, key: String, value: String) {
        // ENRP FIX: a settings.ini without [client] silently dropped name / ip / port -> the game joined nowhere
        settings.getOrPut(section) { mutableMapOf() }[key] = value
        saveSettings()
    }

    fun removeValue(section: String, key: String) {
        settings[section]?.remove(key)
        saveSettings()
    }

    /** false if the last write failed (full / unavailable storage) */
    var isSaved = true
        private set

    // ENRP FIX: one write instead of many appends; a write error no longer crashes the launcher
    private fun saveSettings() {
        val text = buildString {
            settings.forEach { (section, values) ->
                append("[$section]\n")
                values.forEach { (key, value) -> append("$key = $value\n") }
                append("\n")
            }
        }
        isSaved = try {
            File(filePath).apply { parentFile?.mkdirs() }.writeText(text)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    companion object {
        private const val DEFAULT_SETTINGS = """
            [client]
            name = 
            port = 
            password = 
            debug = 0
            headmove = 0
            dl = 0
            timestamp = 0
            test = 0
            
            [gui]
            hparmourtext = 0
            damageinformer = 1
            text3dinveh = 1
            Font = arial.ttf
            FontSize = 30.000000
            FontOutline = 2
            fps = 60
            ChatHeightSize = 288
            ChatFontSize = 27
            ChatMaxMessages = -1
            cutout = 0
            androidKeyboard = 1
            outfit = 1
            Chat = 1
            VoiceButton = 1
            NicknameStyle = 0
            ButtonPlayer = 0
            ButtonVehicle = 0
            VoiceVolume = 50
            StreamVolume = 50
        """
    }
}