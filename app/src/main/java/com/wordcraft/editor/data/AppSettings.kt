package com.wordcraft.editor.data

import android.content.Context
import com.wordcraft.editor.model.PaperSize

class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences("wordcraft_settings_v2", Context.MODE_PRIVATE)

    var defaultPaperSize: PaperSize
        get() {
            val name = prefs.getString("paper_size", PaperSize.A4.name) ?: PaperSize.A4.name
            return try { PaperSize.valueOf(name) } catch (_: Exception) { PaperSize.A4 }
        }
        set(value) = prefs.edit().putString("paper_size", value.name).apply()

    var defaultFontFamily: String
        get() = prefs.getString("font_family", "sans-serif") ?: "sans-serif"
        set(value) = prefs.edit().putString("font_family", value).apply()

    var autoSaveEnabled: Boolean
        get() = prefs.getBoolean("auto_save", true)
        set(value) = prefs.edit().putBoolean("auto_save", value).apply()

    var darkCanvasDefault: Boolean
        get() = prefs.getBoolean("dark_canvas", false)
        set(value) = prefs.edit().putBoolean("dark_canvas", value).apply()

    var showRulerDefault: Boolean
        get() = prefs.getBoolean("show_ruler", true)
        set(value) = prefs.edit().putBoolean("show_ruler", value).apply()

    var spellCheckEnabled: Boolean
        get() = prefs.getBoolean("spell_check", true)
        set(value) = prefs.edit().putBoolean("spell_check", value).apply()
}
