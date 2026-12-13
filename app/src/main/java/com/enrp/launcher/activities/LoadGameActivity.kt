package com.enrp.launcher.activities

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.View
import androidx.core.content.ContextCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import com.enrp.game.R
import com.enrp.game.core.NativeLibs
import com.enrp.game.core.Samp
import com.enrp.game.databinding.LauncherLoadGameActivityBinding
import com.enrp.launcher.common.BaseActivity
import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.data.GameFileInfo
import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.EndlessCacheDownloader
import com.enrp.launcher.endless.EndlessCacheService
import com.enrp.launcher.endless.EndlessCacheUpdater
import com.enrp.launcher.endless.EndlessConfig
import com.enrp.launcher.endless.EndlessDialogs
import com.enrp.launcher.endless.Session
import com.enrp.launcher.endless.showUpdateAvailable
import com.enrp.launcher.endless.showRetry
import com.enrp.launcher.model.ObjectFileDownloader
import com.enrp.launcher.service.FileCheckService
import com.enrp.launcher.storage.Storage
import com.enrp.launcher.utils.GpuInfoUtil
import com.enrp.launcher.utils.GsonStore
import com.enrp.launcher.utils.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * After a character is tapped:
 *  "Loading the map…" (silent update check) → first start only: "GAME NOT INSTALLED" → download (PAUSE / CANCEL) →
 *  "Unpacking files %" → "Loading the map…" → game (same screen, min 4 s) → "Connecting to the server…".
 *
 * ENDLESS: updates work per file straight from cache.zip (EndlessCacheUpdater): the zip's own file list
 * (size + CRC-32 of every file) is compared with the phone, only files that are new / changed / missing are downloaded.
 */
class LoadGameActivity : BaseActivity<LauncherLoadGameActivityBinding>(
    bindingInflater = { LauncherLoadGameActivityBinding.inflate(it) },
    enableBackNavigation = false
) {
    private lateinit var session: Session
    private var finishedDownload = false
    private var repairTried = false
    /** ENDLESS: the player pressed INSTALL NOW in "GAME NOT INSTALLED" */
    private var installConfirmed = false
    /** ENDLESS: the full download is paused (PAUSE) */
    private var paused = false
    /** ENDLESS: a per-file update runs (no PAUSE / CANCEL there) */
    private var updating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = Session(this)
        setupDownloadUi()
        EndlessApi.PublicIp.prefetch()   // direct-DB debug mode only; never waited for
        checkUpdates()
    }

    /**
     * ENDLESS (performance): the auto-login window is requested right away, IN PARALLEL with the game-file check,
     * instead of after it. startGame() then calls play() again: if this request is still running the two are merged
     * (EndlessApi single-flight), if it already finished less than a minute ago nothing is sent at all.
     */
    private fun openTicketEarly() {
        val name = session.characterName ?: return
        val token = session.token ?: return
        val server = session.server()
        val spawn = session.spawnChoice
        EndlessApi.scope.launch { try { EndlessApi.play(token, name, server.id, spawn) } catch (_: Throwable) { } }
    }

    // ---------------- UI helpers ----------------

    /**
     * ENDLESS (CityRazX style): the player never sees technical steps ("Checking for updates", "Checking game files").
     * Only the first install shows real progress ("Unpacking files 45%"); every other step is the same calm
     * "Loading the map…" screen that the game itself continues (game_load_screen.xml).
     */
    private fun showCircle(text: String) {
        val firstInstallStep = text.startsWith("Unpacking") || text.contains('%')
        binding.circleText.text = if (firstInstallStep) text else "Loading the map…"
        binding.circleSub.text = if (firstInstallStep) "First start only – next time the game opens straight away"
                                 else "Welcome to BREVO MOBILE RP"
        binding.circleLayer.visibility = View.VISIBLE
        binding.downloadLayer.visibility = View.GONE
    }

    private fun showDownload() {
        binding.circleLayer.visibility = View.GONE
        binding.downloadLayer.visibility = View.VISIBLE
    }

    private fun setupDownloadUi() {
        binding.downloadBar.progress = 0
        binding.downloadPause.setOnClickListener { togglePause() }
        binding.downloadCancel.setOnClickListener { askCancel() }
    }

    private fun setDownloadProgress(percent: Int) {
        binding.downloadBar.progress = percent.coerceIn(0, 100)
        binding.downloadPercent.text = "${percent.coerceIn(0, 100)}%"
    }

    private fun setDownloadButtonsVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        binding.downloadPause.visibility = v
        binding.downloadCancel.visibility = v
    }

    // ---------------- question box (GAME NOT INSTALLED / CANCEL DOWNLOAD?) ----------------

    private fun showPrompt(title: String, text: String, left: String, right: String,
                           onLeft: () -> Unit, onRight: () -> Unit) {
        binding.promptTitle.text = title
        binding.promptText.text = text
        binding.promptLeft.text = left
        binding.promptRight.text = right
        binding.promptLeft.setOnClickListener { hidePrompt(); onLeft() }
        binding.promptRight.setOnClickListener { hidePrompt(); onRight() }
        binding.promptLayer.visibility = View.VISIBLE
    }

    private fun hidePrompt() { binding.promptLayer.visibility = View.GONE }

    /** ENDLESS (CityRazX style): first start – ask before the big download. A half download is continued. */
    private fun showInstallPrompt() {
        val half = getExternalFilesDir(null)?.let { File(it, ".endless_dl/endless_cache.zip.part").length() > 0 } == true
        binding.downloadTitle.text = if (half) "Download paused" else "Game not installed"
        binding.downloadSize.text = ""
        binding.downloadSpeed.text = ""
        setDownloadProgress(0)
        setDownloadButtonsVisible(false)
        showDownload()
        val base = if (half)
            "The download of the BREVO MOBILE RP game files was stopped.\n\nDo you want to continue it now?"
        else
            "BREVO MOBILE RP game files are not installed on your device.\n\nDo you want to download and install the game files now?"
        showPrompt(if (half) "CONTINUE DOWNLOAD" else "GAME NOT INSTALLED", base, "EXIT",
            if (half) "CONTINUE" else "INSTALL NOW",
            onLeft = { backHome() },
            onRight = { installConfirmed = true; downloadFullCache() })
        // the real size of the game files, as soon as the server answers
        lifecycleScope.launch {
            val size = try { EndlessCacheDownloader.remoteSize() } catch (e: Exception) { -1L }
            if (size > 0 && binding.promptLayer.visibility == View.VISIBLE && !installConfirmed)
                binding.promptText.text = "$base\n\nDownload size: ${EndlessCacheDownloader.fmt(size)}"
        }
    }

    // ---------------- PAUSE / RESUME / CANCEL ----------------

    private fun togglePause() {
        if (updating) return
        if (!paused) {
            paused = true
            EndlessCacheService.pause()
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            binding.downloadPause.text = "RESUME"
            binding.downloadTitle.text = "Download paused"
            binding.downloadSpeed.text = ""
        } else {
            paused = false
            binding.downloadPause.text = "PAUSE"
            binding.downloadTitle.text = "Downloading game files"
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            try {
                EndlessCacheService.start(this)
            } catch (e: Exception) {
                paused = true
                binding.downloadPause.text = "RESUME"
                binding.downloadTitle.text = "Download paused"
                EndlessDialogs.showError(this, "DOWNLOAD ERROR", "Could not continue the download.\nPress RESUME again.")
            }
        }
    }

    private fun askCancel() {
        if (updating) return
        showPrompt("CANCEL DOWNLOAD?",
            "The part of the game files downloaded so far will be deleted.\nYou can start the download again later.",
            "BACK", "CANCEL DOWNLOAD",
            onLeft = { },
            onRight = {
                EndlessCacheService.cancel(this)
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                backHome()
            })
    }

    // ---------------- 1. check ----------------

    private fun checkUpdates() {
        showCircle("Checking for updates")
        // ENRP: the file check reads the whole file list – done off the main thread
        lifecycleScope.launch {
            // ENDLESS FIX: right after the app opens, Android sometimes reports the storage as "not ready" for a
            // moment. Before, that counted as "every file missing" and sent players with a full game to the download.
            var root = getExternalFilesDir(null)
            var tries = 0
            while ((root == null || !root.isDirectory) && tries++ < 10) { delay(300); root = getExternalFilesDir(null) }
            if (root == null) {
                EndlessDialogs.showError(this@LoadGameActivity, "STORAGE ERROR",
                    "Phone storage is not ready.\nWait a moment and press PLAY again.") { backHome() }
                return@launch
            }
            val outdated = session.cacheVersion != EndlessConfig.CACHE_VERSION
            if (!outdated && !session.unpackPending) openTicketEarly()   // a download is not expected
            val missing = withContext(Dispatchers.IO) { missingGameFiles() }
            checkUpdates(missing)
        }
    }

    private fun checkUpdates(missing: List<String>) {
        val root = getExternalFilesDir(null)
        // ENDLESS: a download / update is still running in the background (screen was reopened): just show it
        if (EndlessCacheService.isRunning) {
            if (EndlessCacheService.isUpdate) showUpdateProgress() else downloadFullCache()
            return
        }
        // ENDLESS: per-file updates straight from cache.zip – only new / changed files are downloaded
        val canPatch = EndlessConfig.AUTO_FILE_UPDATES && root != null && session.cacheInstalled &&
            !session.unpackPending && EndlessCacheDownloader.hasIndex(root)
        if (canPatch && root != null) { checkFileUpdates(root, missing); return }

        // 1) whole cache missing (first start, or files deleted) OR a newer cache was published
        //    (EndlessConfig.CACHE_VERSION raised) -> download the full cache zip
        val outdated = session.cacheVersion != EndlessConfig.CACHE_VERSION
        if (missing.isNotEmpty() || outdated || session.unpackPending) {
            if (outdated && !EndlessCacheService.isRunning) {
                // an old finished zip from the previous version must not be reused
                getExternalFilesDir(null)?.let { java.io.File(it, ".endless_dl/endless_cache.zip").delete() }
            }
            downloadFullCache(); return
        }
        // 2) cache present: optional per-file updates, otherwise start
        // ENDLESS: the files were checked a moment ago – launchGame() does not scan them a second time
        if (!EndlessConfig.USE_MANIFEST_UPDATES) { launchGame(filesVerified = true); return }
        lifecycleScope.launch {
            val manifest = withContext(Dispatchers.IO) { fetchManifest() }
            if (manifest == null) {
                if (session.cacheInstalled) {
                    launchGame() // offline / host down: play with the files we have
                } else {
                    EndlessDialogs.showError(this@LoadGameActivity, "UPDATE ERROR",
                        "Could not reach the game files server.\nCheck your internet and try again.") { backHome() }
                }
                return@launch
            }
            Storage.saveGameFileInfo(this@LoadGameActivity, manifest)
            val format = withContext(Dispatchers.IO) {
                try { GpuInfoUtil.getGpuTextureFormat() } catch (e: Exception) { "etc" }
            }
            Storage.clearDownloadFiles(this@LoadGameActivity)
            startService(Intent(this@LoadGameActivity, FileCheckService::class.java)
                .putExtra("preferredTextureFormat", format))

            while (!Storage.getFilesCheck(this@LoadGameActivity)) delay(400)
            val toDownload = Storage.getDownloadFiles(this@LoadGameActivity)

            when {
                toDownload.isEmpty() -> launchGame()
                session.cacheInstalled -> {
                    val size = formatSize(toDownload.sumOf { it.zipSize }.toDouble())
                    EndlessDialogs.showUpdateAvailable(this@LoadGameActivity, size,
                        onDownload = { startDownload(toDownload) },
                        onLater = { backHome() })
                }
                else -> startDownload(toDownload)
            }
        }
    }

    // ---------------- 1b. per-file updates from cache.zip (EndlessCacheUpdater) ----------------

    private fun checkFileUpdates(root: File, missing: List<String>) {
        val outdated = session.cacheVersion != EndlessConfig.CACHE_VERSION
        lifecycleScope.launch {
            val res = EndlessCacheUpdater.check(root, session.cacheStamp, missing, outdated)
            when (res) {
                is EndlessCacheUpdater.Result.UpToDate -> {
                    session.cacheStamp = res.stamp
                    if (outdated) { session.cacheVersion = EndlessConfig.CACHE_VERSION; openTicketEarly() }
                    launchGame(filesVerified = true)
                }
                is EndlessCacheUpdater.Result.Changes -> {
                    val plan = res.plan
                    if (plan.repairOnly) startFileUpdate(plan)   // only restoring files that went missing: no question
                    else EndlessDialogs.showUpdateAvailable(this@LoadGameActivity, formatSize(plan.downloadBytes.toDouble()),
                        onDownload = { startFileUpdate(plan) },
                        onLater = { backHome() })
                }
                is EndlessCacheUpdater.Result.NeedFull -> {
                    android.util.Log.w("EndlessUpdate", "full download needed: ${res.reason}")
                    if (missing.isNotEmpty()) downloadFullCacheFresh()
                    else EndlessDialogs.showUpdateAvailable(this@LoadGameActivity, formatSize(res.zipSize.toDouble()),
                        onDownload = { downloadFullCacheFresh() },
                        onLater = { backHome() })
                }
                EndlessCacheUpdater.Result.Offline -> {
                    // host not reachable: play with the files we have (if they are complete)
                    when {
                        missing.isEmpty() && !outdated -> launchGame(filesVerified = true)
                        outdated -> downloadFullCacheFresh()
                        else -> downloadFullCache()
                    }
                }
            }
        }
    }

    /** a NEW cache.zip on the host: a finished / half zip of the old one must not be reused */
    private fun downloadFullCacheFresh() {
        session.cacheStamp = null
        getExternalFilesDir(null)?.let { File(it, ".endless_dl").deleteRecursively() }
        downloadFullCache()
    }

    private fun startFileUpdate(plan: EndlessCacheUpdater.Plan) {
        try {
            askNotificationPermission()
            EndlessCacheService.startUpdate(this, plan)
        } catch (e: Exception) {
            EndlessDialogs.showError(this, "UPDATE ERROR", "Could not start the update.\nPress PLAY again.") { backHome() }
            return
        }
        showUpdateProgress()
    }

    private fun showUpdateProgress() {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        retryAction = { checkUpdates() }   // TRY AGAIN: check again, finished parts are kept
        updating = true
        setDownloadButtonsVisible(false)
        binding.downloadTitle.text = "Downloading update"
        binding.downloadSize.text = ""
        binding.downloadSpeed.text = ""
        setDownloadProgress(0)
        showDownload()
        observeCacheService()
    }

    private fun fetchManifest(): GameFileInfo? = try {
        val conn = URL("${EndlessConfig.CACHE_BASE_URL}/manifest.json").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000; conn.readTimeout = 20_000
        conn.setRequestProperty("Cache-Control", "no-cache")
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        GsonStore.gson.fromJson(text, GameFileInfo::class.java)?.takeIf { it.files.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    // ---------------- 2a. full cache (one zip) ----------------

    // ENDLESS: the download runs in EndlessCacheService (foreground service + notification),
    // so it continues when the player leaves the app. This screen only shows the progress.
    private var cacheObserverStarted = false
    private var retryAction: () -> Unit = { downloadFullCache() }
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* works without it too */ }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            try { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) } catch (e: Exception) {}
        }
    }

    private fun downloadFullCache() {
        if (getExternalFilesDir(null) == null) {
            EndlessDialogs.showError(this, "STORAGE ERROR", "Phone storage is not available.") { backHome() }
            return
        }
        // ENDLESS: first install – ask first. A running download, a repair or an update is not asked again.
        if (!installConfirmed && !EndlessCacheService.isRunning && !session.cacheInstalled) {
            showInstallPrompt(); return
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        retryAction = { downloadFullCache() }
        paused = false
        updating = false
        binding.downloadPause.text = "PAUSE"
        setDownloadButtonsVisible(true)
        binding.downloadTitle.text = "Downloading game files"
        binding.downloadSize.text = ""
        binding.downloadSpeed.text = ""
        setDownloadProgress(0)
        showDownload()

        askNotificationPermission()
        try {
            EndlessCacheService.start(this)
        } catch (e: Exception) {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            EndlessDialogs.showError(this, "DOWNLOAD ERROR", "Could not start the download.\nPress PLAY again.") { backHome() }
            return
        }
        observeCacheService()
    }

    private fun observeCacheService() {
        if (cacheObserverStarted) return
        cacheObserverStarted = true
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                EndlessCacheService.state.collect { st ->
                    when (st) {
                        is EndlessCacheService.State.Downloading -> {
                            val p = st.progress
                            showDownload()
                            setDownloadProgress(p.percent)
                            binding.downloadSize.text =
                                if (p.total > 0) "${EndlessCacheDownloader.fmt(p.done)}/${EndlessCacheDownloader.fmt(p.total)}"
                                else EndlessCacheDownloader.fmt(p.done) // server didn't send the size
                            binding.downloadSpeed.text =
                                if (p.bytesPerSec > 0) "${EndlessCacheDownloader.fmt(p.bytesPerSec)}/s" else ""
                        }
                        is EndlessCacheService.State.Unpacking -> {
                            setDownloadProgress(100)
                            showCircle("Unpacking files ${st.percent}%")
                        }
                        is EndlessCacheService.State.Verifying -> {
                            setDownloadProgress(100)
                            showCircle("Checking game files ${st.percent}%")
                        }
                        is EndlessCacheService.State.Done -> {
                            EndlessCacheService.consumeResult(this@LoadGameActivity)
                            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            launchGame()
                        }
                        is EndlessCacheService.State.Error -> {
                            EndlessCacheService.consumeResult(this@LoadGameActivity)
                            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            // ENDLESS: TRY AGAIN continues the download where it stopped (no need to go back to PLAY)
                            EndlessDialogs.showRetry(this@LoadGameActivity,
                                if (updating) "UPDATE ERROR" else "DOWNLOAD ERROR", st.message,
                                onRetry = { retryAction() }, onClose = { backHome() })
                        }
                        is EndlessCacheService.State.Idle -> {}
                    }
                }
            }
        }
    }

    // ---------------- 2b. per-file updates (manifest) + 3. unpack ----------------

    private fun startDownload(files: List<FileInfo>) {
        val need = files.sumOf { it.zipSize + it.fileSize }
        val free = try { StatFs(getExternalFilesDir(null)!!.path).availableBytes } catch (e: Exception) { Long.MAX_VALUE }
        if (need > free) {
            EndlessDialogs.showError(this, "NOT ENOUGH SPACE",
                "The game needs ${formatSize(need.toDouble())} free.\nYou have ${formatSize(free.toDouble())}.")
            return
        }
        File(getExternalFilesDir(null), "CINFO.BIN").delete()
        File(getExternalFilesDir(null), "models/MINFO.BIN").delete()

        updating = true
        setDownloadButtonsVisible(false)
        binding.downloadTitle.text = if (session.cacheInstalled) "Downloading update" else "Downloading game files"
        setDownloadProgress(0)
        showDownload()

        val dl = ObjectFileDownloader
        dl.reset()
        dl.startService(this, files, EndlessConfig.CACHE_BASE_URL)
        dl.bindService(this)

        dl.downloadState.observe(this) { st ->
            if (st == null) return@observe
            if (st.errorMessage != null) {
                EndlessDialogs.showError(this, "DOWNLOAD ERROR", st.errorMessage)
                return@observe
            }
            setDownloadProgress(st.progressPercent)
            binding.downloadSize.text = "${st.downloadedSize}/${st.totalSize}".replace(" ", "")
            binding.downloadSpeed.text = st.speed
        }
        dl.allDownloadedState.observe(this) { done ->
            if (done == true) { setDownloadProgress(100); showCircle("Unpacking files") }
        }
        dl.unzipState.observe(this) { st ->
            if (st != null && !st.isUnzipped) {
                EndlessDialogs.showError(this, "UNPACKING ERROR", st.message)
            }
        }
        dl.allUnzippedState.observe(this) { done ->
            if (done == true && !finishedDownload) {
                finishedDownload = true
                Storage.clearDownloadFiles(this)
                session.cacheInstalled = true
                launchGame()
            }
        }
    }

    // ---------------- 4. game ----------------

    private fun launchGame(filesVerified: Boolean = false) {
        if (!EndlessCacheService.isRunning) EndlessCacheService.consumeResult(this)
        val name = session.characterName
        val token = session.token
        if (name.isNullOrEmpty() || token.isNullOrEmpty()) { backHome(); return }
        val server = session.server()
        showCircle("Checking game files")
        lifecycleScope.launch {
            val root = getExternalFilesDir(null)
            // ENRP: archives that were already damaged inside cache.zip -> the game would crash on "Loading Map"
            val damaged = withContext(Dispatchers.IO) { root?.let { EndlessCacheDownloader.damagedMessage(it) } }
            if (damaged != null && EndlessConfig.BLOCK_DAMAGED_ARCHIVES) {
                EndlessDialogs.showError(this@LoadGameActivity, "GAME FILES DAMAGED", damaged) { backHome() }
                return@launch
            }
            val missing = if (filesVerified) emptyList<String>() else withContext(Dispatchers.IO) { missingGameFiles() }
            startGame(name, token, server, missing)
        }
    }

    private fun startGame(name: String, token: String, server: EndlessConfig.Server, missing: List<String>) {
        showCircle("Loading Map")
        // The game crashes while loading the map if its data files are missing – check first.
        if (missing.isNotEmpty()) {
            android.util.Log.e("EndlessCache", "cache is missing: " + missing.joinToString())   // developer info: check CACHE_ZIP_URL
            if (!repairTried) {
                // ENRP FIX: repair automatically once (download the cache again) instead of crashing on "Loading Map"
                repairTried = true
                session.cacheVersion = -1
                getExternalFilesDir(null)?.let { File(it, ".endless_dl/endless_cache.zip").delete() }
                downloadFullCache()
                return
            }
            EndlessDialogs.showError(this, "GAME FILES MISSING",
                "Some game files are missing:\n" + missing.take(4).joinToString("\n") +
                "\n\nPlease try again. If this keeps happening, contact support.") { backHome() }
            return
        }
        // ENRP FIX: the map needs free RAM / storage; very low storage made the game crash while loading
        val free = try { StatFs(getExternalFilesDir(null)!!.path).availableBytes } catch (e: Exception) { Long.MAX_VALUE }
        if (free < 150L * 1024 * 1024) {
            EndlessDialogs.showError(this, "NOT ENOUGH SPACE",
                "Free at least 150 MB on your phone and press PLAY again.") { backHome() }
            return
        }

        lifecycleScope.launch {
            try {
                // auto-login window + chosen spawn point. Already opened by openTicketEarly() a moment ago → skipped;
                // still running → joined (single-flight), so PLAY never waits for two requests.
                if (EndlessApi.ticketAgeMs(name, session.spawnChoice) > 60_000L) EndlessApi.play(token, name, server.id, session.spawnChoice)
                session.launchTicketName = name
                session.launchTicketAt = System.currentTimeMillis()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e   // ENRP FIX: screen was closed - not an error
            } catch (e: Exception) {
                EndlessDialogs.showError(this@LoadGameActivity, "CONNECTION ERROR", e.message ?: "Try again.") { backHome() }
                return@launch
            }
            // ENRP FIX: a storage error while writing settings.ini crashed the launcher (uncaught IOException)
            val saved = withContext(Dispatchers.IO) {
                try {
                    val settings = SettingsManager(this@LoadGameActivity)
                    settings.setValue("client", "name", name)
                    settings.setValue("client", "ip", server.ip)
                    settings.setValue("client", "port", server.port.toString())
                    // BREVO: account for the gamemode (sent by the client right after joining, see nova_auth.cpp)
                    val novaChar = com.enrp.launcher.endless.NovaLocalApi.character(session.token, name)
                    settings.setValue("nova", "email", session.token ?: "")
                    settings.setValue("nova", "password", com.enrp.launcher.endless.NovaLocalApi.password(session.token))
                    settings.setValue("nova", "sex", (novaChar?.sex ?: 1).toString())
                    settings.setValue("nova", "skin", (novaChar?.skin ?: 78).toString())
                    settings.setValue("nova", "age", (novaChar?.age ?: 18).toString())
                    settings.setValue("nova", "origin", (novaChar?.origin?.takeIf { it > 0 } ?: 6).toString())
                    File(getExternalFilesDir(null), "CINFO.BIN").delete()
                    File(getExternalFilesDir(null), "models/MINFO.BIN").delete()
                    settings.isSaved
                } catch (e: Exception) { false }
            }
            if (!saved) {
                EndlessDialogs.showError(this@LoadGameActivity, "STORAGE ERROR",
                    "Could not save the game settings.\nFree some space and press PLAY again.") { backHome() }
                return@launch
            }
            Storage.saveServerConnect(this@LoadGameActivity, server.id)
            // ENRP FIX: if the player went to the home screen while we waited for the server, Android blocks the
            // game start and the launcher closed itself -> nothing on screen. Now it waits until it is visible again.
            // ENRP: the logs of the last game session become *_prev.txt, the new session writes fresh log.txt /
            // crash_log.txt (Settings -> Download log puts both into the report)
            withContext(Dispatchers.IO) { com.enrp.launcher.utils.CrashLogger.rotateBeforeLaunch(this@LoadGameActivity) }
            // ENRP: check the game engine libraries before starting (a broken one = native crash we can't catch)
            val libs = withContext(Dispatchers.IO) {
                try { NativeLibs.prepare(this@LoadGameActivity) } catch (e: Exception) { NativeLibs.Status.OK }
            }
            when (libs) {
                NativeLibs.Status.APK_DAMAGED -> {
                    EndlessDialogs.showError(this@LoadGameActivity, "APP DAMAGED",
                        "Part of the game engine is damaged on this phone (${NativeLibs.lastProblem}).\n\n" +
                        "Uninstall BREVO MOBILE RP, install it again, and press PLAY.") { backHome() }
                    return@launch
                }
                NativeLibs.Status.KEEPS_CRASHING -> {
                    EndlessDialogs.showRetry(this@LoadGameActivity, "GAME COULD NOT START",
                        "The game stopped while starting the last times.\n\n" +
                        "1. Restart your phone.\n2. If it happens again, uninstall BREVO MOBILE RP and install it again.\n" +
                        "3. Still not working: Settings → Download log and send it to support.",
                        onRetry = { NativeLibs.resetFailures(this@LoadGameActivity); backHome() },
                        onClose = { backHome() })
                    return@launch
                }
                NativeLibs.Status.OK -> Unit
            }
            withStarted {
                NativeLibs.markLaunching(this@LoadGameActivity)
                val intent = Intent(this@LoadGameActivity, Samp::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(intent)
                overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
                finish()
            }
        }
    }

    /**
     * Files the game opens while loading the map:
     *  - cpp/multiplayer/game/hooks.cpp NvFOpen (SAMP/...)
     *  - cpp/multiplayer/game/Streaming.cpp InitImageList (TEXDB/<name>.IMG) – a missing IMG crashed "Loading Map".
     * Checked case-insensitively (zip tools often change the case of names).
     */
    private fun missingGameFiles(): List<String> {
        val root = getExternalFilesDir(null) ?: return listOf("(storage not available)")
        val missing = listOf(
            "SAMP/main.scm", "SAMP/script.img", "SAMP/gta.dat", "SAMP/peds.ide",
            "SAMP/vehicles.ide", "SAMP/handling.cfg", "SAMP/weapon.dat",
            "texdb/gta3.img", "texdb/gta_int.img", "texdb/samp.img", "texdb/sampcol.img",
            "data"
        ).filter { !existsIgnoreCase(root, it) }.toMutableList()
        // skins live in skins.img (classic cache) or player.img (Gold Russia style cache) – one of them is enough
        if (!existsIgnoreCase(root, "texdb/skins.img") && !existsIgnoreCase(root, "texdb/player.img"))
            missing += "texdb/player.img"
        // ENRP: every game data file from the last unpack must still be there with the same size
        missing += EndlessCacheDownloader.quickCheck(root)
        return missing.distinct()
    }

    private fun existsIgnoreCase(root: File, rel: String): Boolean {
        var cur = root
        for (part in rel.split('/')) {
            val exact = File(cur, part)
            cur = if (exact.exists()) exact
            else cur.listFiles()?.firstOrNull { it.name.equals(part, ignoreCase = true) } ?: return false
        }
        return cur.isDirectory || cur.length() > 0
    }

    private fun backHome() {
        replaceActivity(HomeActivity::class.java)
        finish()
    }

    private fun formatSize(bytes: Double): String = when {
        bytes >= 1_073_741_824 -> String.format("%.2f GB", bytes / 1_073_741_824)
        bytes >= 1_048_576 -> String.format("%.2f MB", bytes / 1_048_576)
        bytes >= 1024 -> String.format("%.2f KB", bytes / 1024)
        else -> "${bytes.toLong()} B"
    }

    override fun onDestroy() {
        ObjectFileDownloader.unbindService(this)
        super.onDestroy()
    }
}
