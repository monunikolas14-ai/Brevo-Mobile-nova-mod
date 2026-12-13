package com.enrp.launcher.endless

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.enrp.game.R
import com.enrp.launcher.activities.LoadGameActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * ENDLESS: downloads + unpacks the game cache in a foreground service, so it keeps going
 * when the player leaves the app. A notification shows the progress; when it is finished
 * the player gets "Download complete – tap to play".
 */
class EndlessCacheService : Service() {

    sealed class State {
        object Idle : State()
        data class Downloading(val progress: EndlessCacheDownloader.Progress) : State()
        data class Unpacking(val percent: Int) : State()
        /** ENRP: every unpacked file is read back and checked */
        data class Verifying(val percent: Int) : State()
        object Done : State()
        data class Error(val message: String) : State()
    }

    companion object {
        private const val CHANNEL_ID = "endless_cache_download"
        private const val NOTIFY_PROGRESS = 7101
        private const val NOTIFY_RESULT = 7102

        private val _state = MutableStateFlow<State>(State.Idle)
        val state: StateFlow<State> = _state

        @Volatile var isRunning = false
            private set

        /** ENDLESS: true while a per-file update (EndlessCacheUpdater) runs instead of the full download */
        @Volatile var isUpdate = false
            private set
        @Volatile private var pendingPlan: EndlessCacheUpdater.Plan? = null
        private const val EXTRA_UPDATE = "endless_update"

        /** ENDLESS: download + install only the changed files of [plan]. */
        fun startUpdate(context: Context, plan: EndlessCacheUpdater.Plan) {
            if (isRunning) return
            if (_state.value is State.Done || _state.value is State.Error) _state.value = State.Idle
            pendingPlan = plan
            ContextCompat.startForegroundService(context,
                Intent(context, EndlessCacheService::class.java).putExtra(EXTRA_UPDATE, true))
        }

        fun start(context: Context) {
            if (isRunning) return
            pendingPlan = null
            // a new run: forget the result of an older one
            if (_state.value is State.Done || _state.value is State.Error) _state.value = State.Idle
            ContextCompat.startForegroundService(context, Intent(context, EndlessCacheService::class.java))
        }

        /** ENDLESS: the running service (null when nothing runs) – used by PAUSE / CANCEL */
        @Volatile private var instance: java.lang.ref.WeakReference<EndlessCacheService>? = null

        /**
         * ENDLESS: PAUSE – stops the download, the half file (.part) stays on the phone.
         * [start] later continues exactly where it stopped.
         */
        fun pause() { instance?.get()?.stopDownload(deleteFiles = false) }

        /**
         * ENDLESS: CANCEL – stops the download and deletes everything downloaded so far.
         * Works also when the download is paused (nothing running): then only the files are deleted.
         */
        fun cancel(context: Context) {
            val svc = instance?.get()
            if (svc != null && isRunning) svc.stopDownload(deleteFiles = true)
            else context.getExternalFilesDir(null)?.let { File(it, ".endless_dl").deleteRecursively() }
        }

        /** the screen has handled Done / Error */
        fun consumeResult(context: Context) {
            _state.value = State.Idle
            NotificationManagerCompat.from(context).cancel(NOTIFY_RESULT)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    /** ENDLESS: a PAUSE / CANCEL that is still finishing – a new download waits for it (no two writers on one file) */
    private var stopping: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotify = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = java.lang.ref.WeakReference(this)
    }

    /** ENDLESS: PAUSE / CANCEL. Waits until the download really stopped writing, then (CANCEL) deletes the files. */
    private fun stopDownload(deleteFiles: Boolean) {
        if (!isRunning) return
        val running = job
        job = null
        isRunning = false
        isUpdate = false
        _state.value = State.Idle
        releaseWakeLock()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) {}
        stopping = scope.launch {
            try { running?.cancelAndJoin() } catch (e: Exception) {}
            if (deleteFiles) getExternalFilesDir(null)?.let { File(it, ".endless_dl").deleteRecursively() }
            if (!isRunning) stopSelf()   // RESUME pressed in the meantime: keep the service
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val first = progressNotification("Preparing download…", 0, indeterminate = true)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                startForeground(NOTIFY_PROGRESS, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else
                startForeground(NOTIFY_PROGRESS, first)
        } catch (e: Exception) {
            // Android refused the foreground service (rare): download only while the app is open
        }

        if (job?.isActive == true) return START_NOT_STICKY
        isRunning = true
        acquireWakeLock()
        NotificationManagerCompat.from(this).cancel(NOTIFY_RESULT)

        val plan = pendingPlan
        isUpdate = intent?.getBooleanExtra(EXTRA_UPDATE, false) == true && plan != null
        if (isUpdate && plan != null) { runUpdate(plan); return START_NOT_STICKY }

        job = scope.launch {
            stopping?.join()
            val gameDir = getExternalFilesDir(null)
            if (gameDir == null) {
                finishWith(State.Error("Phone storage is not available."))
                return@launch
            }
            try {
                val zip = EndlessCacheDownloader.download(gameDir) { p ->
                    if (!isRunning) return@download   // PAUSE / CANCEL pressed: ignore a late progress update
                    _state.value = State.Downloading(p)
                    val text = if (p.total > 0)
                        "${EndlessCacheDownloader.fmt(p.done)} / ${EndlessCacheDownloader.fmt(p.total)}" +
                            (if (p.bytesPerSec > 0) "  •  ${EndlessCacheDownloader.fmt(p.bytesPerSec)}/s" else "")
                    else EndlessCacheDownloader.fmt(p.done)
                    updateProgress("Downloading game files ${p.percent}%", text, p.percent, p.total <= 0)
                }
                val session = Session(this@EndlessCacheService)
                // files are being replaced: until every check has passed, the cache counts as "not installed",
                // so an interrupted / failed unpack is done again on the next PLAY (the zip is reused)
                EndlessCacheDownloader.clearIndex(gameDir)
                session.unpackPending = true

                // 1) unpack everything (size + CRC-32 of each file checked while writing)
                _state.value = State.Unpacking(0)
                updateProgress("Unpacking files", "0%", 0, false, force = true)
                val entries = EndlessCacheDownloader.unpack(zip, gameDir) { pct ->
                    _state.value = State.Unpacking(pct)
                    updateProgress("Unpacking files", "$pct%", pct, false)
                }

                // 2) read every file back from the storage and check it carefully
                _state.value = State.Verifying(0)
                updateProgress("Checking game files", "0%", 0, false, force = true)
                var report = EndlessCacheDownloader.verify(gameDir, entries) { pct ->
                    _state.value = State.Verifying(pct)
                    updateProgress("Checking game files", "$pct%", pct, false)
                }

                // 3) files that were not stored correctly: extract just those again, then check them again
                if (report.badFiles.isNotEmpty()) {
                    android.util.Log.w("EndlessCache", "repairing ${report.badFiles.size} files: " + report.badFiles.take(10))
                    val again = report.badFiles.toSet()
                    _state.value = State.Unpacking(0)
                    updateProgress("Repairing files", "0%", 0, false, force = true)
                    EndlessCacheDownloader.unpack(zip, gameDir, again) { pct ->
                        _state.value = State.Unpacking(pct)
                        updateProgress("Repairing files", "$pct%", pct, false)
                    }
                    _state.value = State.Verifying(0)
                    val second = EndlessCacheDownloader.verify(gameDir, entries.filter { it.path in again }) { pct ->
                        _state.value = State.Verifying(pct)
                        updateProgress("Checking game files", "$pct%", pct, false)
                    }
                    if (second.badFiles.isNotEmpty()) {
                        zip.delete()   // unpackPending stays true: next PLAY downloads everything again
                        throw EndlessCacheDownloader.CacheException(
                            "${second.badFiles.size} game files could not be saved correctly (e.g. ${second.badFiles.first()}).\n" +
                            "Free some space on your phone and press PLAY again.")
                    }
                    report = EndlessCacheDownloader.Report(emptyList(), report.damagedArchives + second.damagedArchives)
                }

                // 4) all good: save the file list for the quick check before every start, delete the zip
                File(gameDir, "CINFO.BIN").delete()
                File(gameDir, "models/MINFO.BIN").delete()
                EndlessCacheDownloader.finish(zip, gameDir, entries, report.damagedArchives.distinct())
                session.cacheInstalled = true
                session.cacheVersion = EndlessConfig.CACHE_VERSION
                session.cacheStamp = null   // next PLAY compares the zip's file list once and remembers the host's answer
                session.unpackPending = false
                if (report.damagedArchives.isNotEmpty() && EndlessConfig.BLOCK_DAMAGED_ARCHIVES)
                    finishWith(State.Error(EndlessCacheDownloader.damagedMessage(gameDir) ?: "Some game files are damaged."))
                else
                    finishWith(State.Done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finishWith(State.Error(e.message ?: "Could not download the game files."))
            }
        }
        return START_NOT_STICKY
    }

    /** ENDLESS: per-file update – only the changed files are downloaded out of cache.zip. */
    private fun runUpdate(plan: EndlessCacheUpdater.Plan) {
        job = scope.launch {
            stopping?.join()
            val gameDir = getExternalFilesDir(null)
            if (gameDir == null) { finishWith(State.Error("Phone storage is not available.")); return@launch }
            try {
                updateProgress("Downloading update", EndlessCacheDownloader.fmt(plan.downloadBytes), 0, false, force = true)
                EndlessCacheUpdater.apply(gameDir, plan) { p ->
                    if (!isRunning) return@apply
                    _state.value = State.Downloading(p)
                    val text = "${EndlessCacheDownloader.fmt(p.done)} / ${EndlessCacheDownloader.fmt(p.total)}" +
                        (if (p.bytesPerSec > 0) "  •  ${EndlessCacheDownloader.fmt(p.bytesPerSec)}/s" else "")
                    updateProgress("Downloading update ${p.percent}%", text, p.percent, false)
                }
                val session = Session(this@EndlessCacheService)
                session.cacheInstalled = true
                session.cacheVersion = EndlessConfig.CACHE_VERSION
                session.cacheStamp = plan.stamp
                pendingPlan = null
                val damaged = EndlessCacheDownloader.damagedMessage(gameDir)
                if (damaged != null && EndlessConfig.BLOCK_DAMAGED_ARCHIVES) finishWith(State.Error(damaged))
                else finishWith(State.Done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("EndlessUpdate", "update failed", e)
                finishWith(State.Error(e.message ?: "Could not download the update."))
            }
        }
    }

    private fun finishWith(result: State) {
        val wasUpdate = isUpdate
        _state.value = result
        isRunning = false
        isUpdate = false
        releaseWakeLock()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) {}
        when (result) {
            is State.Done -> if (wasUpdate) resultNotification("Update installed", "Game files are up to date. Tap to play!")
                             else resultNotification("Download complete", "Game files are ready. Tap to play!")
            is State.Error -> resultNotification("Download stopped", result.message.replace("\n", " "))
            else -> {}
        }
        stopSelf()
    }

    // ---------------------------------------------------------------- notifications
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Game files download", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Progress of the game files download"
            ch.setShowBadge(false)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun openGameIntent(): PendingIntent {
        val i = Intent(this, LoadGameActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(this, 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun progressNotification(title: String, percent: Int, text: String = "", indeterminate: Boolean = false) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.grx_ic_down)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, percent, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openGameIntent())
            .build()

    private fun updateProgress(title: String, text: String, percent: Int, indeterminate: Boolean, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotify < 1000) return // Android drops notifications updated too often
        lastNotify = now
        notify(NOTIFY_PROGRESS, progressNotification(title, percent, text, indeterminate))
    }

    private fun resultNotification(title: String, text: String) {
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.grx_ic_down)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openGameIntent())
            .build()
        notify(NOTIFY_RESULT, n)
    }

    private fun notify(id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try { NotificationManagerCompat.from(this).notify(id, n) } catch (e: SecurityException) {}
    }

    // ---------------------------------------------------------------- wake lock (screen off)
    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "endless:cache").apply {
                setReferenceCounted(false)
                acquire(3 * 60 * 60 * 1000L) // max 3 h
            }
        } catch (e: Exception) {}
    }

    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (e: Exception) {}
        wakeLock = null
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: dataSync services get max 6 h per day. Stop cleanly; PLAY resumes the download.
        job?.cancel()
        finishWith(State.Error("Download paused by Android. Open the game and press PLAY to continue."))
    }

    override fun onDestroy() {
        if (isRunning) {
            // killed while running (e.g. swiped away): the .part file stays, PLAY continues it
            isRunning = false
            isUpdate = false
            if (_state.value !is State.Done) _state.value = State.Idle
        }
        releaseWakeLock()
        if (instance?.get() === this) instance = null
        scope.cancel()
        super.onDestroy()
    }
}
