package com.arcalc.audcalc.providers

object ArtworkResolver {

    private val ytThumbRegex = Regex(
        """/(?:default|mqdefault|hqdefault|sddefault|hq720)\.(jpg|webp)(?:\?.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val googleSizeRegex = Regex("""=(?:w\d+-h\d+|s\d+)[^\s?]*$""")
    private val scSizeRegex = Regex("""-(?:large|t50x50|t120x120|t200x200|t300x300)\.(jpg|jpeg|png)$""", RegexOption.IGNORE_CASE)
    private val itunesSizeRegex = Regex("""\b\d+x\d+bb\b""", RegexOption.IGNORE_CASE)
    private val deezerSizeRegex = Regex("""/\d+x\d+-\d+-\d+-\d+-\d+\.jpg$""", RegexOption.IGNORE_CASE)

    fun upgradeArtworkUrl(url: String?): String {
        val raw = url?.trim().orEmpty()
        if (raw.isBlank()) return ""

        if (raw.contains("i.ytimg.com", ignoreCase = true) ||
            raw.contains("img.youtube.com", ignoreCase = true) ||
            raw.contains("i9.ytimg.com", ignoreCase = true)
        ) {
            if (ytThumbRegex.containsMatchIn(raw)) {
                return raw.replace(ytThumbRegex, "/maxresdefault.jpg")
            }
            return raw
        }

        if (raw.contains("lh3.googleusercontent.com", ignoreCase = true) ||
            raw.contains("yt3.ggpht.com", ignoreCase = true) ||
            raw.contains("yt3.googleusercontent.com", ignoreCase = true)
        ) {
            return if (googleSizeRegex.containsMatchIn(raw)) {
                raw.replace(googleSizeRegex, "=w1080-h1080-l90-rj")
            } else {
                raw
            }
        }

        if (raw.contains("sndcdn.com", ignoreCase = true)) {
            return if (scSizeRegex.containsMatchIn(raw)) {
                raw.replace(scSizeRegex, "-t500x500.jpg")
            } else {
                raw
            }
        }

        if (raw.contains("mzstatic.com", ignoreCase = true)) {
            return if (itunesSizeRegex.containsMatchIn(raw)) {
                raw.replace(itunesSizeRegex, "1000x1000bb")
            } else {
                raw
            }
        }

        if (raw.contains("dzcdn.net", ignoreCase = true) || raw.contains("deezer.com", ignoreCase = true)) {
            if (deezerSizeRegex.containsMatchIn(raw)) {
                return raw.replace(deezerSizeRegex, "/1000x1000-000000-80-0-0.jpg")
            }
            return raw
                .replace("/250x250-", "/1000x1000-")
                .replace("/500x500-", "/1000x1000-")
        }

        return raw
            .replace("250x250", "1000x1000")
            .replace("300x300", "1000x1000")
    }

    fun getArtworkFallbackChain(url: String?): List<String> {
        val raw = url?.trim().orEmpty()
        if (raw.isBlank()) return emptyList()

        val chain = LinkedHashSet<String>()
        val upgraded = upgradeArtworkUrl(raw)
        if (upgraded.isNotBlank()) chain.add(upgraded)

        if (raw.contains("i.ytimg.com", ignoreCase = true) ||
            raw.contains("img.youtube.com", ignoreCase = true) ||
            raw.contains("i9.ytimg.com", ignoreCase = true)
        ) {
            if (ytThumbRegex.containsMatchIn(raw)) {
                chain.add(raw.replace(ytThumbRegex, "/sddefault.jpg"))
                chain.add(raw.replace(ytThumbRegex, "/hqdefault.jpg"))
            }
        } else if (raw.contains("lh3.googleusercontent.com", ignoreCase = true) ||
            raw.contains("yt3.ggpht.com", ignoreCase = true) ||
            raw.contains("yt3.googleusercontent.com", ignoreCase = true)
        ) {
            if (googleSizeRegex.containsMatchIn(raw)) {
                chain.add(raw.replace(googleSizeRegex, "=w544-h544-l90-rj"))
            }
        } else if (raw.contains("sndcdn.com", ignoreCase = true)) {
            if (scSizeRegex.containsMatchIn(raw)) {
                chain.add(raw.replace(scSizeRegex, "-crop.jpg"))
                chain.add(raw.replace(scSizeRegex, "-large.jpg"))
            }
        } else if (raw.contains("mzstatic.com", ignoreCase = true)) {
            if (itunesSizeRegex.containsMatchIn(raw)) {
                chain.add(raw.replace(itunesSizeRegex, "600x600bb"))
            }
        } else if (raw.contains("dzcdn.net", ignoreCase = true) || raw.contains("deezer.com", ignoreCase = true)) {
            if (deezerSizeRegex.containsMatchIn(raw)) {
                chain.add(raw.replace(deezerSizeRegex, "/500x500-000000-80-0-0.jpg"))
            }
        }

        chain.add(raw)
        return chain.toList()
    }
}
