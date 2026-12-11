package com.arcalc.audcalc

import android.app.Application
import android.content.Intent
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.size.Precision
import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.SettingsStore
import com.arcalc.audcalc.downloader.DownloadManager
import com.arcalc.audcalc.player.EqAudioEngine
import com.arcalc.audcalc.player.PlaybackController
import com.arcalc.audcalc.providers.ContentFilter
import com.arcalc.audcalc.providers.NewPipeOkHttpDownloader
import com.arcalc.audcalc.providers.StreamProviders
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

class AudcalcApp : Application(), ImageLoaderFactory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settings: SettingsStore
        private set
    lateinit var database: AppDatabase
        private set
    lateinit var providers: StreamProviders
        private set
    lateinit var playback: PlaybackController
        private set
    lateinit var downloader: DownloadManager
        private set

    companion object {
        @Volatile
        var isYoutubeDlReady: Boolean = false
            private set

        @Volatile
        var isFfmpegReady: Boolean = false
            private set
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .allowHardware(false)
            .precision(Precision.EXACT)
            .respectCacheHeaders(false)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        installCrashHandler()

        ContentFilter.loadCachedBlocklist(this)

        runCatching {
            NewPipe.init(NewPipeOkHttpDownloader())
        }

        settings = SettingsStore(this)
        ContentFilter.setCustomBlockedTerms(settings.customBlockedTerms.value)
        database = AppDatabase.get(this)
        providers = StreamProviders(this, settings)
        playback = PlaybackController(this, providers, database, appScope)
        downloader = DownloadManager(this, providers, database, appScope)

        EqAudioEngine.apply(settings.eqGains.value, settings.eqPreamp.value)
        EqAudioEngine.applySpatial(settings.spatialMode.value)

        appScope.launch(Dispatchers.IO) {
            runCatching {
                YoutubeDL.getInstance().init(this@AudcalcApp)
                isYoutubeDlReady = true
            }
            runCatching {
                FFmpeg.getInstance().init(this@AudcalcApp)
                isFfmpegReady = true
            }
        }

        // Automatic blocklist sync on app launch AND every 1 hour (3_600_000L ms)
        appScope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching {
                    ContentFilter.syncRemoteBlocklist(this@AudcalcApp)
                }
                delay(3_600_000L)
            }
        }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val intent = Intent(this, CrashActivity::class.java).apply {
                    putExtra(CrashActivity.EXTRA_STACKTRACE, sw.toString())
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(intent)
                exitProcess(1)
            }.onFailure {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }
}
