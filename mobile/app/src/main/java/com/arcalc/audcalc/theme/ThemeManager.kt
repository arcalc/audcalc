package com.arcalc.audcalc.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.arcalc.audcalc.model.ThemeDefinition
import org.json.JSONObject
import java.io.File

object ThemeManager {

    val builtInThemes: List<ThemeDefinition>
        get() = ThemeCatalog.builtInThemes

    fun resolveLegacyThemeId(id: String): String = when (id) {
        "nord" -> "nordic-frost"
        "catppuccin-mocha" -> "midnight-sapphire"
        "catppuccin-latte" -> "arctic-slate"
        "tokyo-night" -> "midnight-sapphire"
        "dracula" -> "lavender-mist"
        "gruvbox-dark" -> "amber-sunset"
        "gruvbox-light" -> "desert-sand"
        else -> id
    }

    fun customThemesDir(context: Context): File =
        File(context.filesDir, "themes").apply { mkdirs() }

    fun loadAllThemes(context: Context): List<ThemeDefinition> {
        val list = builtInThemes.toMutableList()
        val files = customThemesDir(context).listFiles { f -> f.extension.equals("json", true) } ?: return list
        for (file in files.sortedBy { it.name }) {
            runCatching {
                val o = JSONObject(file.readText())
                val id = o.optString("id").trim()
                val name = o.optString("name").trim()
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    val isDark = o.optBoolean("isDark", true)
                    val fb = if (isDark) builtInThemes[2] else builtInThemes[1]
                    val theme = ThemeDefinition(
                        id = id,
                        name = name,
                        isDark = isDark,
                        bgPrimary = o.optString("bgPrimary").ifBlank { fb.bgPrimary },
                        bgSecondary = o.optString("bgSecondary").ifBlank { fb.bgSecondary },
                        bgElevated = o.optString("bgElevated").ifBlank { fb.bgElevated },
                        bgInput = o.optString("bgInput").ifBlank { fb.bgInput },
                        textPrimary = o.optString("textPrimary").ifBlank { fb.textPrimary },
                        textSecondary = o.optString("textSecondary").ifBlank { fb.textSecondary },
                        textMuted = o.optString("textMuted").ifBlank { fb.textMuted },
                        accent = o.optString("accent").ifBlank { fb.accent },
                        accentHover = o.optString("accentHover").ifBlank { fb.accentHover },
                        accentText = o.optString("accentText").ifBlank { fb.accentText },
                        border = o.optString("border").ifBlank { fb.border },
                        borderFocus = o.optString("borderFocus").ifBlank { fb.borderFocus },
                        success = o.optString("success").ifBlank { fb.success },
                        warning = o.optString("warning").ifBlank { fb.warning },
                        error = o.optString("error").ifBlank { fb.error }
                    )
                    val idx = list.indexOfFirst { it.id == id }
                    if (idx >= 0) list[idx] = theme else list.add(theme)
                }
            }
        }
        return list
    }

    fun importCustomThemeJson(context: Context, jsonText: String): ThemeDefinition? = runCatching {
        val o = JSONObject(jsonText)
        val id = o.optString("id").trim()
        val name = o.optString("name").trim()
        if (id.isEmpty() || name.isEmpty()) return null
        val safeName = id.replace(Regex("[^a-zA-Z0-9_-]"), "_") + ".json"
        File(customThemesDir(context), safeName).writeText(o.toString(2))
        loadAllThemes(context).firstOrNull { it.id == id }
    }.getOrNull()

    fun parseColor(hex: String, fallback: Color = Color.Gray): Color = runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)

    fun toColorScheme(t: ThemeDefinition, themeMode: String = "system"): ColorScheme {
        val effectiveDark = when (themeMode) {
            "dark", "oled" -> true
            "light" -> false
            else -> t.isDark
        }
        val useOled = themeMode == "oled"
        val bg = if (useOled) Color.Black else parseColor(t.bgPrimary)
        val surface = if (useOled) Color(0xFF0C0C0C) else parseColor(t.bgSecondary)
        val elevated = if (useOled) Color(0xFF161616) else parseColor(t.bgElevated)
        val text = if (useOled) Color(0xFFF8FAFC) else parseColor(t.textPrimary)
        val text2 = if (useOled) Color(0xFFCBD5E1) else parseColor(t.textSecondary)
        val accent = parseColor(t.accent)
        val accentText = parseColor(t.accentText)
        val border = if (useOled) Color(0xFF242424) else parseColor(t.border)
        val err = parseColor(t.error)

        return if (effectiveDark) {
            darkColorScheme(
                primary = accent,
                onPrimary = accentText,
                secondary = parseColor(t.accentHover),
                onSecondary = accentText,
                background = bg,
                onBackground = text,
                surface = surface,
                onSurface = text,
                surfaceVariant = elevated,
                onSurfaceVariant = text2,
                outline = border,
                error = err
            )
        } else {
            lightColorScheme(
                primary = accent,
                onPrimary = accentText,
                secondary = parseColor(t.accentHover),
                onSecondary = accentText,
                background = bg,
                onBackground = text,
                surface = surface,
                onSurface = text,
                surfaceVariant = elevated,
                onSurfaceVariant = text2,
                outline = border,
                error = err
            )
        }
    }
}
