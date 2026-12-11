package com.arcalc.audcalc.theme

import com.arcalc.audcalc.model.ThemeDefinition

object ThemeCatalog {
    val builtInThemes: List<ThemeDefinition> = listOf(
        ThemeDefinition(
            id = "material-you", name = "Material You Dynamic", isDark = true,
            bgPrimary = "#14161D", bgSecondary = "#1C1F2A", bgElevated = "#252938", bgInput = "#101218",
            textPrimary = "#F3F4F8", textSecondary = "#C2C7D6", textMuted = "#7D859B",
            accent = "#8AB4F8", accentHover = "#AECBFA", accentText = "#0E1A2B",
            border = "#32374A", borderFocus = "#8AB4F8",
            success = "#81C995", warning = "#FDD663", error = "#F28B82"
        ),
        ThemeDefinition(
            id = "warm-parchment", name = "Warm Parchment & Antique Gold", isDark = false,
            bgPrimary = "#FBF6DC", bgSecondary = "#F3ECC8", bgElevated = "#EAE0B4", bgInput = "#FFFDF0",
            textPrimary = "#2B2416", textSecondary = "#5C4A22", textMuted = "#8E7B4E",
            accent = "#7A5C14", accentHover = "#916E1A", accentText = "#FBF6DC",
            border = "#D4C89A", borderFocus = "#7A5C14",
            success = "#2E7D32", warning = "#B26A00", error = "#B71C1C"
        ),
        ThemeDefinition(
            id = "deep-navy", name = "Deep Navy & Gold", isDark = true,
            bgPrimary = "#243C4C", bgSecondary = "#1B2E3B", bgElevated = "#2B4658", bgInput = "#172733",
            textPrimary = "#E6EEF4", textSecondary = "#C2D0D8", textMuted = "#7D96A6",
            accent = "#D4AF37", accentHover = "#E5C454", accentText = "#14222B",
            border = "#3C5A6E", borderFocus = "#D4AF37",
            success = "#4ADE80", warning = "#FBBF24", error = "#F87171"
        ),
        ThemeDefinition(
            id = "oled-black", name = "OLED Pure Black", isDark = true,
            bgPrimary = "#000000", bgSecondary = "#0D0D0D", bgElevated = "#181818", bgInput = "#060606",
            textPrimary = "#F8FAFC", textSecondary = "#CBD5E1", textMuted = "#64748B",
            accent = "#38BDF8", accentHover = "#0EA5E9", accentText = "#000000",
            border = "#242424", borderFocus = "#38BDF8",
            success = "#22C55E", warning = "#EAB308", error = "#EF4444"
        ),
        ThemeDefinition(
            id = "masjid-emerald", name = "Masjid Emerald", isDark = true,
            bgPrimary = "#0B1F1A", bgSecondary = "#102B24", bgElevated = "#163B31", bgInput = "#081713",
            textPrimary = "#ECFDF5", textSecondary = "#A7F3D0", textMuted = "#6EE7B7",
            accent = "#10B981", accentHover = "#34D399", accentText = "#042219",
            border = "#1F4F42", borderFocus = "#10B981",
            success = "#34D399", warning = "#FBBF24", error = "#F87171"
        ),
        ThemeDefinition(
            id = "madinah-mint", name = "Madinah Mint & Gold", isDark = false,
            bgPrimary = "#F1FBF6", bgSecondary = "#E2F4EA", bgElevated = "#CFEAD9", bgInput = "#FFFFFF",
            textPrimary = "#123524", textSecondary = "#2D5A43", textMuted = "#5B826E",
            accent = "#0F766E", accentHover = "#B4831D", accentText = "#FFFFFF",
            border = "#B6DEC8", borderFocus = "#0F766E",
            success = "#15803D", warning = "#B45309", error = "#B91C1C"
        ),
        ThemeDefinition(
            id = "mecca-obsidian", name = "Mecca Royal Obsidian", isDark = true,
            bgPrimary = "#121110", bgSecondary = "#1C1A17", bgElevated = "#28241E", bgInput = "#0B0A09",
            textPrimary = "#FAF6EC", textSecondary = "#DCD0B8", textMuted = "#8E826A",
            accent = "#D4AF37", accentHover = "#F0CE62", accentText = "#15120A",
            border = "#3B3427", borderFocus = "#D4AF37",
            success = "#4ADE80", warning = "#F59E0B", error = "#EF4444"
        ),
        ThemeDefinition(
            id = "andalusian-terracotta", name = "Andalusian Terracotta", isDark = true,
            bgPrimary = "#221614", bgSecondary = "#2E1E1B", bgElevated = "#3C2722", bgInput = "#19100E",
            textPrimary = "#FBF3EF", textSecondary = "#E6CEC4", textMuted = "#A8877C",
            accent = "#E07A5F", accentHover = "#F29C82", accentText = "#24110C",
            border = "#4E342E", borderFocus = "#E07A5F",
            success = "#81B29A", warning = "#F2CC8F", error = "#F28B82"
        ),
        ThemeDefinition(
            id = "desert-sand", name = "Desert Sand Daylight", isDark = false,
            bgPrimary = "#FAF3E8", bgSecondary = "#F1E4D0", bgElevated = "#E6D2B5", bgInput = "#FFFBF5",
            textPrimary = "#332619", textSecondary = "#634C36", textMuted = "#947A61",
            accent = "#A45D27", accentHover = "#C27538", accentText = "#FFFDF9",
            border = "#D9C1A0", borderFocus = "#A45D27",
            success = "#2E7D32", warning = "#C67C00", error = "#C62828"
        ),
        ThemeDefinition(
            id = "midnight-sapphire", name = "Midnight Sapphire", isDark = true,
            bgPrimary = "#0F172A", bgSecondary = "#1E293B", bgElevated = "#273549", bgInput = "#0A101F",
            textPrimary = "#F1F5F9", textSecondary = "#CBD5E1", textMuted = "#64748B",
            accent = "#60A5FA", accentHover = "#93C5FD", accentText = "#0A1526",
            border = "#334155", borderFocus = "#60A5FA",
            success = "#4ADE80", warning = "#FBBF24", error = "#F87171"
        ),
        ThemeDefinition(
            id = "crimson-velvet", name = "Crimson Velvet", isDark = true,
            bgPrimary = "#1C1014", bgSecondary = "#27161C", bgElevated = "#341E26", bgInput = "#140B0E",
            textPrimary = "#FDF2F4", textSecondary = "#E7C2CA", textMuted = "#9B6D78",
            accent = "#E11D48", accentHover = "#FB7185", accentText = "#FFFFFF",
            border = "#482934", borderFocus = "#E11D48",
            success = "#4ADE80", warning = "#FBBF24", error = "#FCA5A5"
        ),
        ThemeDefinition(
            id = "nordic-frost", name = "Nordic Frost", isDark = true,
            bgPrimary = "#2E3440", bgSecondary = "#3B4252", bgElevated = "#434C5E", bgInput = "#272C36",
            textPrimary = "#ECEFF4", textSecondary = "#D8DEE9", textMuted = "#7B88A1",
            accent = "#88C0D0", accentHover = "#81A1C1", accentText = "#2E3440",
            border = "#4C566A", borderFocus = "#88C0D0",
            success = "#A3BE8C", warning = "#EBCB8B", error = "#BF616A"
        ),
        ThemeDefinition(
            id = "cyber-teal", name = "Cyber Teal", isDark = true,
            bgPrimary = "#09181C", bgSecondary = "#0E242B", bgElevated = "#15323B", bgInput = "#061114",
            textPrimary = "#ECFEFF", textSecondary = "#A5F3FC", textMuted = "#5EA5B2",
            accent = "#06B6D4", accentHover = "#22D3EE", accentText = "#04232A",
            border = "#1D4450", borderFocus = "#06B6D4",
            success = "#34D399", warning = "#FBBF24", error = "#FB7185"
        ),
        ThemeDefinition(
            id = "sakura-rose", name = "Sakura Rose", isDark = false,
            bgPrimary = "#FFF5F7", bgSecondary = "#FFE4EA", bgElevated = "#FECDD8", bgInput = "#FFFFFF",
            textPrimary = "#3D1822", textSecondary = "#6E3544", textMuted = "#9F6474",
            accent = "#BE185D", accentHover = "#DB2777", accentText = "#FFFFFF",
            border = "#F6B4C4", borderFocus = "#BE185D",
            success = "#15803D", warning = "#B45309", error = "#B91C1C"
        ),
        ThemeDefinition(
            id = "forest-moss", name = "Forest Moss", isDark = true,
            bgPrimary = "#131C14", bgSecondary = "#1B281D", bgElevated = "#253628", bgInput = "#0E140E",
            textPrimary = "#F0F7EE", textSecondary = "#C2D8C0", textMuted = "#7A9978",
            accent = "#65A30D", accentHover = "#84CC16", accentText = "#101A04",
            border = "#314734", borderFocus = "#65A30D",
            success = "#4ADE80", warning = "#FACC15", error = "#F87171"
        ),
        ThemeDefinition(
            id = "amber-sunset", name = "Amber Sunset", isDark = true,
            bgPrimary = "#1F150D", bgSecondary = "#2B1D12", bgElevated = "#3A281A", bgInput = "#170F09",
            textPrimary = "#FFF8EE", textSecondary = "#EAD2B5", textMuted = "#A88B6B",
            accent = "#F59E0B", accentHover = "#FBBF24", accentText = "#241404",
            border = "#4E3622", borderFocus = "#F59E0B",
            success = "#4ADE80", warning = "#FCD34D", error = "#F87171"
        ),
        ThemeDefinition(
            id = "lavender-mist", name = "Lavender Mist", isDark = false,
            bgPrimary = "#F6F3FF", bgSecondary = "#EAE3FC", bgElevated = "#DDD2FA", bgInput = "#FFFFFF",
            textPrimary = "#261B47", textSecondary = "#4E3D7A", textMuted = "#7C6DA6",
            accent = "#6D28D9", accentHover = "#7C3AED", accentText = "#FFFFFF",
            border = "#C7B8F2", borderFocus = "#6D28D9",
            success = "#15803D", warning = "#B45309", error = "#B91C1C"
        ),
        ThemeDefinition(
            id = "monochrome-ink", name = "Monochrome Ink", isDark = true,
            bgPrimary = "#141414", bgSecondary = "#1E1E1E", bgElevated = "#292929", bgInput = "#0E0E0E",
            textPrimary = "#F5F5F5", textSecondary = "#C7C7C7", textMuted = "#7E7E7E",
            accent = "#E5E5E5", accentHover = "#FFFFFF", accentText = "#141414",
            border = "#383838", borderFocus = "#E5E5E5",
            success = "#4ADE80", warning = "#FBBF24", error = "#F87171"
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
            id = "rosewood-copper", name = "Rosewood Copper", isDark = true,
            bgPrimary = "#1E1312", bgSecondary = "#2A1B19", bgElevated = "#382522", bgInput = "#150D0C",
            textPrimary = "#FBF2EE", textSecondary = "#DFC3B9", textMuted = "#9B7C71",
            accent = "#D97757", accentHover = "#EA9173", accentText = "#21100A",
            border = "#4A322E", borderFocus = "#D97757",
            success = "#4ADE80", warning = "#FBBF24", error = "#F87171"
        ),
        ThemeDefinition(
            id = "arctic-slate", name = "Arctic Slate", isDark = false,
            bgPrimary = "#F1F5F9", bgSecondary = "#E2E8F0", bgElevated = "#CBD5E1", bgInput = "#FFFFFF",
            textPrimary = "#0F172A", textSecondary = "#334155", textMuted = "#64748B",
            accent = "#0284C7", accentHover = "#0369A1", accentText = "#FFFFFF",
            border = "#B6C4D4", borderFocus = "#0284C7",
            success = "#15803D", warning = "#B45309", error = "#B91C1C"
        )
    )
}
