package ntmt.schedule

import android.app.Application
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ntmt.schedule.data.Prefs
import ntmt.schedule.data.ScheduleNotifyMode
import ntmt.schedule.notify.Notify
import ntmt.schedule.notify.WatchReceiver
import ntmt.schedule.notify.CheckTiming
import ntmt.schedule.notify.Push
import ntmt.schedule.notify.ScheduleWorker
import ntmt.schedule.widget.ScheduleWidget
import java.util.concurrent.TimeUnit

class NtmtApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var widgetPaletteUpdate: Job? = null

    override fun onCreate() {
        super.onCreate()
        val prefs = Prefs(this)
        runCatching { Notify.createChannels(this) }
        appScope.launch {
            runCatching {
                prefs.ensureUpdateDefaults()
                val st = prefs.state.first()
                ntmt.schedule.backup.Backup.schedule(this@NtmtApp, st.backup)
                Push.syncUpdates(this@NtmtApp, st.updateChannel, st.updateNotify)
            }
        }
        appScope.launch {
            prefs.state.map { it.watchesSchedule(ScheduleNotifyMode.Server) }
                .distinctUntilChanged().collect(Push::syncSchedule)
        }
        appScope.launch {
            prefs.state.map { if (it.morning && it.group != null) it.morningTime else null }
                .distinctUntilChanged().collect { time ->
                    runCatching { WatchReceiver.arm(this@NtmtApp, time) }
                    if (time != null && CheckTiming.morning(java.time.LocalTime.now(ntmt.schedule.data.NtmtApi.tz), time)) {
                        WatchReceiver.check(this@NtmtApp)
                    }
                }
        }
        runCatching {
            val req = PeriodicWorkRequestBuilder<ScheduleWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "ntmt-watch",
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }
        ScheduleWidget.refresh(this)
        runCatching {
            registerComponentCallbacks(object : ComponentCallbacks {
                override fun onConfigurationChanged(newConfig: Configuration) {
                    refreshWidgetPalette()
                }

                override fun onLowMemory() = Unit
            })
        }
        runCatching {
            ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = refreshWidgetPalette()
            }, IntentFilter(Intent.ACTION_WALLPAPER_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    object : BroadcastReceiver() {
                        override fun onReceive(context: Context, intent: Intent) {
                            if (intent.data?.schemeSpecificPart == "android") refreshWidgetPalette()
                        }
                    },
                    IntentFilter("android.intent.action.OVERLAY_CHANGED").apply { addDataScheme("package") },
                    ContextCompat.RECEIVER_EXPORTED,
                )
            }
            runCatching {
                WallpaperManager.getInstance(this).addOnColorsChangedListener({ _, which ->
                    if (which and WallpaperManager.FLAG_SYSTEM != 0) refreshWidgetPalette()
                }, Handler(Looper.getMainLooper()))
            }
        }
    }

    private fun refreshWidgetPalette() {
        widgetPaletteUpdate?.cancel()
        widgetPaletteUpdate = appScope.launch {
            // Система применяет новые ресурсы Material You после смены обоев.
            delay(400)
            ScheduleWidget.refreshAppearance(this@NtmtApp)
        }
    }
}
