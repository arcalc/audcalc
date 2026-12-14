package com.arcalc.audcalc.providers

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.arcalc.audcalc.data.SettingsStore
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.SuggestionBundle
import com.arcalc.audcalc.model.SuggestionPlaylistRef
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object SuggestionsSyncManager {
    private const val QURAN_URL = "https://raw.githubusercontent.com/arcalc/audcalc/main/suggestions/quran_suggestions.json"
    private const val LECTURES_URL = "https://raw.githubusercontent.com/arcalc/audcalc/main/suggestions/lectures_suggestions.json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun scheduleMandatorySync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<SuggestionsSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "audcalc_mandatory_suggestions_sync",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    suspend fun syncAllWithEtag(context: Context, settings: SettingsStore): Pair<SuggestionBundle, SuggestionBundle> =
        withContext(Dispatchers.IO) {
            val quranJson = fetchWithEtag(context, settings, "quran", QURAN_URL, "quran_suggestions.json")
            val lecturesJson = fetchWithEtag(context, settings, "lectures", LECTURES_URL, "lectures_suggestions.json")
            parseBundle(quranJson) to parseBundle(lecturesJson)
        }

    fun loadLocalOrAsset(context: Context, key: String, assetName: String): SuggestionBundle {
        val cacheFile = File(context.filesDir, "suggestions_$key.json")
        val raw = when {
            cacheFile.exists() -> runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
            else -> null
        } ?: runCatching {
            context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("{}")
        return parseBundle(raw)
    }

    private fun fetchWithEtag(
        context: Context,
        settings: SettingsStore,
        key: String,
        url: String,
        assetName: String
    ): String {
        val cacheFile = File(context.filesDir, "suggestions_$key.json")
        val etag = settings.getSuggestionEtag(key)
        runCatching {
            val req = Request.Builder().url(url).apply {
                if (etag.isNotEmpty() && cacheFile.exists()) {
                    header("If-None-Match", etag)
                }
            }.build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 304 && cacheFile.exists()) {
                    return cacheFile.readText(Charsets.UTF_8)
                }
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.isNotBlank()) {
                        val obj = JSONObject(body)
                        if (obj.has("items")) {
                            cacheFile.writeText(body, Charsets.UTF_8)
                            resp.header("ETag")?.let { settings.setSuggestionEtag(key, it) }
                            return body
                        }
                    }
                }
            }
        }
        if (cacheFile.exists()) {
            runCatching { return cacheFile.readText(Charsets.UTF_8) }
        }
        return runCatching {
            context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("{}")
    }

    fun parseBundle(rawJson: String): SuggestionBundle {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return SuggestionBundle("", emptyList(), emptyList())
        val type = obj.optString("type")
        val playlistsArr = obj.optJSONArray("playlists")
        val playlists = buildList {
            if (playlistsArr != null) {
                for (i in 0 until playlistsArr.length()) {
                    val p = playlistsArr.optJSONObject(i) ?: continue
                    add(
                        SuggestionPlaylistRef(
                            id = p.optString("id"),
                            title = p.optString("title"),
                            titleEn = p.optString("title_en"),
                            url = p.optString("url"),
                            source = Source.fromKey(p.optString("source", "youtube"))
                        )
                    )
                }
            }
        }
        val itemsArr = obj.optJSONArray("items")
        val items = buildList {
            if (itemsArr != null) {
                for (i in 0 until itemsArr.length()) {
                    val it = itemsArr.optJSONObject(i) ?: continue
                    val t = Track.fromJson(it)
                    if (t.id.isNotEmpty() && t.title.isNotEmpty()) add(t)
                }
            }
        }
        return SuggestionBundle(type = type, playlists = playlists, items = items)
    }
}

class SuggestionsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsStore(applicationContext)
        return runCatching {
            SuggestionsSyncManager.syncAllWithEtag(applicationContext, settings)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
