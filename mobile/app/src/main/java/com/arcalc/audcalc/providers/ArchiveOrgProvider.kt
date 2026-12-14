package com.arcalc.audcalc.providers

import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.StreamInfo
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object ArchiveOrgProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun search(
        query: String,
        collectionId: String = "",
        limit: Int = 25
    ): List<Track> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val qExpr = buildString {
            append("(").append(clean).append(") AND mediatype:(audio)")
            if (collectionId.isNotBlank()) {
                append(" AND collection:(").append(collectionId.trim()).append(")")
            }
        }
        val encoded = URLEncoder.encode(qExpr, "UTF-8")
        val url = "https://archive.org/advancedsearch.php?q=$encoded" +
            "&fl[]=identifier,title,creator,collection,avg_rating&rows=$limit&page=1&output=json"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "audcalc/4.0.0 (https://github.com/arcalc/audcalc)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string().orEmpty()
                val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until docs.length()) {
                        val d = docs.optJSONObject(i) ?: continue
                        val id = d.optString("identifier")
                        val title = d.optString("title", id)
                        if (id.isBlank()) continue
                        val creator = when (val c = d.opt("creator")) {
                            is org.json.JSONArray -> c.optString(0)
                            is String -> c
                            else -> "Archive.org"
                        }
                        add(
                            Track(
                                id = id,
                                source = Source.ArchiveOrg,
                                title = title,
                                artist = creator.ifBlank { "Archive.org" },
                                album = collectionId.ifBlank { "Internet Archive Audio" },
                                category = "Archive.org",
                                webUrl = "https://archive.org/details/$id",
                                coverUrl = "https://archive.org/services/img/$id"
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun resolveStream(
        identifier: String,
        preferredFormats: List<String> = listOf("FLAC", "OPUS", "OGG", "M4A", "MP3")
    ): StreamInfo? = withContext(Dispatchers.IO) {
        val cleanId = identifier.substringAfter("details/").substringBefore("/").trim()
        if (cleanId.isEmpty()) return@withContext null
        val url = "https://archive.org/metadata/$cleanId"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "audcalc/4.0.0 (https://github.com/arcalc/audcalc)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val root = JSONObject(resp.body?.string().orEmpty())
                val files = root.optJSONArray("files") ?: return@withContext null
                val server = root.optString("d1").ifBlank { root.optString("server") }
                val dir = root.optString("dir")
                val candidates = mutableListOf<Pair<String, Double>>()
                for (i in 0 until files.length()) {
                    val f = files.optJSONObject(i) ?: continue
                    val name = f.optString("name")
                    val ext = name.substringAfterLast('.', "").uppercase()
                    if (ext in listOf("FLAC", "OPUS", "OGG", "M4A", "MP3", "WAV", "AAC")) {
                        val dur = f.optString("length").toDoubleOrNull() ?: 0.0
                        candidates.add(name to dur)
                    }
                }
                val chosen = preferredFormats.firstNotNullOfOrNull { fmt ->
                    candidates.firstOrNull { (name, _) -> name.substringAfterLast('.', "").equals(fmt, ignoreCase = true) }
                } ?: candidates.firstOrNull() ?: return@withContext null

                val encodedName = URLEncoder.encode(chosen.first, "UTF-8").replace("+", "%20")
                val streamUrl = if (server.isNotBlank() && dir.isNotBlank()) {
                    "https://$server$dir/$encodedName"
                } else {
                    "https://archive.org/download/$cleanId/$encodedName"
                }
                StreamInfo(
                    audioUrl = streamUrl,
                    headers = mapOf("User-Agent" to "audcalc/4.0.0 (https://github.com/arcalc/audcalc)"),
                    durationMs = (chosen.second * 1000.0).toLong()
                )
            }
        }.getOrNull()
    }

    suspend fun testConnectivity(endpoint: String = "https://archive.org/advancedsearch.php?q=quran&rows=1&output=json"): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(endpoint).head().build()
                client.newCall(req).execute().use { it.isSuccessful || it.code in 200..399 }
            }.getOrDefault(false)
        }
}
