package com.arcalc.audcalc.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object SearchSuggestionsProvider {

    private val http = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    fun curatedQuickChips(isArabic: Boolean): List<String> = if (isArabic) {
        listOf(
            "سورة البقرة",
            "تلاوات خاشعة",
            "أذكار الصباح والمساء",
            "الرقية الشرعية",
            "سورة الكهف",
            "قصص الأنبياء",
            "سيرة نبوية",
            "أناشيد بدون موسيقى"
        )
    } else {
        listOf(
            "Surah Al-Baqarah",
            "Quran Recitation",
            "Morning & Evening Adhkar",
            "Ruqyah Shariah",
            "Surah Al-Kahf",
            "Prophets Stories",
            "Seerah",
            "Nasheed No Music"
        )
    }

    suspend fun fetchSuggestions(
        query: String,
        history: List<String>,
        isArabic: Boolean
    ): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        if (ContentFilter.isMusicQuery(q)) return@withContext emptyList()

        val out = LinkedHashSet<String>()

        // 1. Matching user search history
        history.filter { it.contains(q, ignoreCase = true) }
            .filterNot { ContentFilter.isMusicQuery(it) }
            .take(3)
            .forEach { out.add(it) }

        // 2. Offline Quran Surahs & Featured Reciters
        val qLower = q.lowercase()
        QuranApiProvider.featuredReciters
            .filter { it.nameAr.contains(q) || it.nameEn.lowercase().contains(qLower) }
            .take(3)
            .forEach { reciter ->
                val label = if (isArabic) reciter.nameAr else reciter.nameEn
                if (!ContentFilter.isMusicQuery(label)) out.add(label)
            }

        QuranApiProvider.all114Surahs
            .filter { it.nameAr.contains(q) || it.nameEn.lowercase().contains(qLower) }
            .take(4)
            .forEach { surah ->
                val label = if (isArabic) "سورة ${surah.nameAr}" else "Surah ${surah.nameEn}"
                if (!ContentFilter.isMusicQuery(label)) out.add(label)
            }

        // 3. Live YouTube Autocomplete API (strictly filtered)
        runCatching {
            val enc = URLEncoder.encode(q, "UTF-8")
            val hl = if (isArabic) "ar" else "en"
            val req = Request.Builder()
                .url("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=$hl&q=$enc")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val body = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
            if (body.isNotBlank()) {
                val root = JSONArray(body)
                val arr = root.optJSONArray(1)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank() && !ContentFilter.isMusicQuery(s)) {
                            out.add(s)
                            if (out.size >= 10) break
                        }
                    }
                }
            }
        }

        out.take(10)
    }
}
