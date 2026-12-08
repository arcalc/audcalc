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

    val builtInThemes: List<ThemeDefinition> = listOf(
        ThemeDefinition(
            id = "warm-parchment", name = "Warm Parchment & Antique Gold", isDark = false,
            bgPrimary = "#FBF6DC", bgSecondary = "#F3ECC8", bgElevated = "#EAE0B4", bgInput = "#FFFDF0",
            textPrimary = "#2B2416", textSecondary = "#5C4A22", textMuted = "#8E7B4E",
            accent = "#7A5C14", accentHover = "#916E1A", accentText = "#FBF6DC",
            border = "#D4C89A", borderFocus = "#7A5C14",
            success = "#2E7D32", warning = "#B26A00", error = "#B71C1C"
        ),
        ThemeDefinition(
            id = "deep-navy", name = "Deep Navy", isDark = true,
            bgPrimary = "#243C4C", bgSecondary = "#1B2E3B", bgElevated = "#2B4658", bgInput = "#172733",
            textPrimary = "#E6EEF4", textSecondary = "#ACBCBF", textMuted = "#6E8898",
            accent = "#5289AD", accentHover = "#669EC2", accentText = "#F4FCFB",
            border = "#3C5A6E", borderFocus = "#5289AD",
            success = "#4ADE80", warning = "#FBBF24", error = "#F87171"
        ),
        ThemeDefinition(
            id = "catppuccin-mocha", name = "Catppuccin Mocha", isDark = true,
            bgPrimary = "#1E1E2E", bgSecondary = "#181825", bgElevated = "#313244", bgInput = "#11111B",
            textPrimary = "#CDD6F4", textSecondary = "#BAC2DE", textMuted = "#6C7086",
            accent = "#CBA6F7", accentHover = "#89B4FA", accentText = "#11111B",
            border = "#45475A", borderFocus = "#CBA6F7",
            success = "#A6E3A1", warning = "#F9E2AF", error = "#F38BA8"
        ),
        ThemeDefinition(
            id = "catppuccin-latte", name = "Catppuccin Latte", isDark = false,
            bgPrimary = "#EFF1F5", bgSecondary = "#E6E9EF", bgElevated = "#CCD0DA", bgInput = "#FFFFFF",
            textPrimary = "#4C4F69", textSecondary = "#5C5F77", textMuted = "#8C8FA1",
            accent = "#8839EF", accentHover = "#1E66F5", accentText = "#EFF1F5",
            border = "#BCC0CC", borderFocus = "#8839EF",
            success = "#40A02B", warning = "#DF8E1D", error = "#D20F39"
        ),
        ThemeDefinition(
            id = "nord", name = "Nord", isDark = true,
            bgPrimary = "#2E3440", bgSecondary = "#3B4252", bgElevated = "#434C5E", bgInput = "#272C36",
            textPrimary = "#ECEFF4", textSecondary = "#D8DEE9", textMuted = "#7B88A1",
            accent = "#88C0D0", accentHover = "#81A1C1", accentText = "#2E3440",
            border = "#4C566A", borderFocus = "#88C0D0",
            success = "#A3BE8C", warning = "#EBCB8B", error = "#BF616A"
        ),
        ThemeDefinition(
            id = "gruvbox-dark", name = "Gruvbox Dark", isDark = true,
            bgPrimary = "#282828", bgSecondary = "#3C3836", bgElevated = "#504945", bgInput = "#1D2021",
            textPrimary = "#EBDBB2", textSecondary = "#D5C4A1", textMuted = "#928374",
            accent = "#D79921", accentHover = "#FE8019", accentText = "#1D2021",
            border = "#665C54", borderFocus = "#FE8019",
            success = "#B8BB26", warning = "#FABD2F", error = "#FB4934"
        ),
        ThemeDefinition(
            id = "gruvbox-light", name = "Gruvbox Light", isDark = false,
            bgPrimary = "#FBF1C7", bgSecondary = "#EBDBB2", bgElevated = "#D5C4A1", bgInput = "#F9F5D7",
            textPrimary = "#3C3836", textSecondary = "#504945", textMuted = "#7C6F64",
            accent = "#B57614", accentHover = "#AF3A03", accentText = "#FBF1C7",
            border = "#BDAE93", borderFocus = "#AF3A03",
            success = "#79740E", warning = "#B57614", error = "#9D0006"
        ),
        ThemeDefinition(
            id = "tokyo-night", name = "Tokyo Night", isDark = true,
            bgPrimary = "#1A1B26", bgSecondary = "#24283B", bgElevated = "#2F354D", bgInput = "#16161E",
            textPrimary = "#C0CAF5", textSecondary = "#A9B1D6", textMuted = "#565F89",
            accent = "#7AA2F7", accentHover = "#BB9AF7", accentText = "#16161E",
            border = "#3B4261", borderFocus = "#7AA2F7",
            success = "#9ECE6A", warning = "#E0AF68", error = "#F7768E"
        ),
        ThemeDefinition(
            id = "dracula", name = "Dracula", isDark = true,
            bgPrimary = "#282A36", bgSecondary = "#343746", bgElevated = "#44475A", bgInput = "#21222C",
            textPrimary = "#F8F8F2", textSecondary = "#BFBFBF", textMuted = "#6272A4",
            accent = "#BD93F9", accentHover = "#FF79C6", accentText = "#21222C",
            border = "#44475A", borderFocus = "#BD93F9",
            success = "#50FA7B", warning = "#F1FA8C", error = "#FF5555"
        ),
        ThemeDefinition(
            id = "solarized-dark", name = "Solarized Dark", isDark = true,
            bgPrimary = "#002B36", bgSecondary = "#073642", bgElevated = "#0D4655", bgInput = "#00212B",
            textPrimary = "#FDF6E3", textSecondary = "#93A1A1", textMuted = "#586E75",
            accent = "#268BD2", accentHover = "#B58900", accentText = "#FDF6E3",
            border = "#184E5C", borderFocus = "#268BD2",
            success = "#859900", warning = "#B58900", error = "#DC322F"
        ),
        ThemeDefinition(
            id = "solarized-light", name = "Solarized Light", isDark = false,
            bgPrimary = "#FDF6E3", bgSecondary = "#EEE8D5", bgElevated = "#E2DAC2", bgInput = "#FFFDF5",
            textPrimary = "#073642", textSecondary = "#586E75", textMuted = "#93A1A1",
            accent = "#268BD2", accentHover = "#CB4B16", accentText = "#FDF6E3",
            border = "#D3CBB3", borderFocus = "#268BD2",
            success = "#859900", warning = "#B58900", error = "#DC322F"
        ),
        ThemeDefinition(
            id = "oled-black", name = "OLED Pitch Black", isDark = true,
            bgPrimary = "#000000", bgSecondary = "#121212", bgElevated = "#1E1E1E", bgInput = "#0A0A0A",
            textPrimary = "#F8FAFC", textSecondary = "#CBD5E1", textMuted = "#64748B",
            accent = "#38BDF8", accentHover = "#0EA5E9", accentText = "#000000",
            border = "#262626", borderFocus = "#38BDF8",
            success = "#22C55E", warning = "#EAB308", error = "#EF4444"
        )
    )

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
                    val fb = if (isDark) builtInThemes[1] else builtInThemes[0]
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

    fun toColorScheme(t: ThemeDefinition): ColorScheme {
        val bg = parseColor(t.bgPrimary)
        val surface = parseColor(t.bgSecondary)
        val elevated = parseColor(t.bgElevated)
        val text = parseColor(t.textPrimary)
        val text2 = parseColor(t.textSecondary)
        val accent = parseColor(t.accent)
        val accentText = parseColor(t.accentText)
        val border = parseColor(t.border)
        val err = parseColor(t.error)
        return if (t.isDark) {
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
