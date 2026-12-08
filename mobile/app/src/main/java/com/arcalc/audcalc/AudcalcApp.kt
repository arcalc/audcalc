package com.arcalc.audcalc

import android.app.Application
import android.content.Intent
import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.SettingsStore
import com.arcalc.audcalc.downloader.DownloadManager
import com.arcalc.audcalc.player.EqAudioEngine
import com.arcalc.audcalc.player.PlaybackController
import com.arcalc.audcalc.providers.StreamProviders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

class AudcalcApp : Application() {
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

    override fun onCreate() {
        super.onCreate()
        installCrashHandler()

        settings = SettingsStore(this)
        database = AppDatabase.get(this)
        providers = StreamProviders(this, settings)
        playback = PlaybackController(this, providers, database, appScope)
        downloader = DownloadManager(this, providers, database, appScope)

        EqAudioEngine.apply(settings.eqGains.value, settings.eqPreamp.value)
        EqAudioEngine.applySpatial(settings.spatialMode.value)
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
