package com.enrp.launcher.service

import android.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.enrp.launcher.data.DownloadState
import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.data.UnzipState
import com.enrp.launcher.utils.toListModel
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.zip.ZipFile

class FileDownloadService : Service() {

    private val notificationId = 1
    private val files = mutableListOf<FileInfo>()
    private var apiUrl = ""
    private var totalSize = 0.0
    private var lastTime = System.currentTimeMillis()
    private var downloadedFilesCount = 0
    private var unzippedFilesCount = 0

    private val downloadLiveData = MutableLiveData<DownloadState>()
    val downloadState: LiveData<DownloadState> = downloadLiveData

    private val unzipLiveData = MutableLiveData<UnzipState>()
    val unzipState: LiveData<UnzipState> = unzipLiveData

    private val allDownloadedLiveData = MutableLiveData<Boolean>()
    val allDownloadedState: LiveData<Boolean> = allDownloadedLiveData

    private val allUnzippedLiveData = MutableLiveData<Boolean>()
    val allUnzippedState: LiveData<Boolean> = allUnzippedLiveData

    private lateinit var notificationManager: NotificationManager
    private lateinit var notificationBuilder: NotificationCompat.Builder

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): FileDownloadService = this@FileDownloadService
    }

    override fun onCreate() {
        super.onCreate()
        notificationBuilder = createNotificationBuilder()
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(notificationId, notificationBuilder.build())
        createNotificationChannel()
    }

    override fun onDestroy() {
        deleteNotification()
        clearCacheFolder()
        stopSelf()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        apiUrl = intent?.getStringExtra("apiUrl") ?: ""
        intent?.getStringExtra("files")?.let { filesJson ->
            files.addAll(filesJson.toListModel(FileInfo::class.java))
        }

        totalSize = files.sumOf { it.zipSize.toDouble() }
        lastTime = System.currentTimeMillis()

        startDownloadProcess()
        return START_STICKY
    }

    private fun startDownloadProcess() {
        CoroutineScope(Dispatchers.IO).launch {
            val downloadTasks = prepareDownloadTasks(files)
            downloadFiles(downloadTasks)
        }
    }

    private suspend fun downloadFiles(tasks: List<Pair<String, String>>) {
        withContext(Dispatchers.IO) {
            var currentDownloadedSize = 0.0
            val retryList = mutableListOf<Pair<String, String>>()

            for ((url, path) in tasks) {
                val fileInfo = files.find { "$apiUrl/zip/${it.filePath}" == url }
                val fileSize = fileInfo?.zipSize ?: 0L

                if (!hasEnoughSpace(fileSize)) {
                    withContext(Dispatchers.Main) {
                        downloadLiveData.value = DownloadState(
                            currentFile = path,
                            speed = "",
                            downloadedSize = formatSize(currentDownloadedSize),
                            totalSize = formatSize(totalSize),
                            progressPercent = 0,
                            errorMessage = "Not enough free space to download the game files."
                        )
                    }
                    return@withContext
                }

                var success = false
                var retryCount = 0
                val maxRetries = 3

                while (!success && retryCount < maxRetries) {
                    try {
                        val connection = URL(url).openConnection() as HttpURLConnection
                        connection.connectTimeout = 10000
                        connection.readTimeout = 30000
                        connection.connect()

                        val file = File(path)
                        file.parentFile?.mkdirs()

                        connection.inputStream.use { input ->
                            FileOutputStream(file).use { output ->
                                val buffer = ByteArray(8192)
                                var bytesRead: Int
                                var bytesDownloadedSinceLastUpdate = 0L

                                while (input.read(buffer).also { bytesRead = it } != -1) {
                                    output.write(buffer, 0, bytesRead)
                                    currentDownloadedSize += bytesRead
                                    bytesDownloadedSinceLastUpdate += bytesRead

                                    val currentTime = System.currentTimeMillis()
                                    if (currentTime - lastTime > 500) {
                                        val timeDiff = currentTime - lastTime
                                        val speed = if (timeDiff > 0) {
                                            (bytesDownloadedSinceLastUpdate * 1000) / timeDiff
                                        } else 0L
                                        val progressPercent = ((currentDownloadedSize / totalSize) * 100).toInt()

                                        val progressState = DownloadState(
                                            currentFile = file.name.removeSuffix(".zip"),
                                            speed = formatSpeed(speed),
                                            downloadedSize = formatSize(currentDownloadedSize),
                                            totalSize = formatSize(totalSize),
                                            progressPercent = progressPercent
                                        )

                                        withContext(Dispatchers.Main) {
                                            downloadLiveData.value = progressState
                                            updateDownloadNotification(progressState)
                                        }

                                        lastTime = currentTime
                                        bytesDownloadedSinceLastUpdate = 0
                                    }
                                }
                            }
                        }

                        try {
                            Files.setPosixFilePermissions(
                                file.toPath(),
                                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
                            )
                        } catch (e: Exception) {
                           //aaaaaaaaaaaaaaaaaaaaa
                        }

                        success = true
                        downloadedFilesCount++

                    } catch (e: Exception) {
                        retryCount++
                        if (retryCount >= maxRetries) {
                            retryList.add(Pair(url, path))
                        }
                        delay(1000L * retryCount)
                    }
                }
            }

            if (retryList.isNotEmpty()) {
                delay(3000)
                downloadFiles(retryList)
            } else {
                withContext(Dispatchers.Main) {
                    allDownloadedLiveData.value = true
                }
            }
        }
    }

    private fun baseDownloadPath(): String {
        return "${getExternalFilesDir(null)?.parentFile?.toString()}/cache/"
    }

    private fun hasEnoughSpace(fileSize: Long): Boolean {
        val path = getExternalFilesDir(null)?.path ?: return false
        return StatFs(path).availableBytes >= fileSize
    }

    fun startUnzipProcess() {
        CoroutineScope(Dispatchers.IO).launch {
            updateUnzipperNotification()

            for (fileInfo in files) {
                val zipPath = baseDownloadPath() + fileInfo.filePath
                val targetPath = zipPath.replace("cache", "files").removeSuffix(".zip")
                unzipFile(zipPath, targetPath)
            }
        }
    }

    private fun prepareDownloadTasks(files: List<FileInfo>): List<Pair<String, String>> {
        return files.map {
            Pair("$apiUrl/zip/${it.filePath}", baseDownloadPath() + it.filePath)
        }
    }

    private fun formatSpeed(bytesPerSecond: Long): String {
        return when {
            bytesPerSecond > 1_073_741_824 -> String.format("%.2f GB/s", bytesPerSecond / 1_073_741_824.0)
            bytesPerSecond > 1_048_576 -> String.format("%.2f MB/s", bytesPerSecond / 1_048_576.0)
            bytesPerSecond > 1024 -> String.format("%.2f KB/s", bytesPerSecond / 1024.0)
            else -> "$bytesPerSecond B/s"
        }
    }

    private fun formatSize(bytes: Double): String {
        return when {
            bytes > 1_073_741_824 -> String.format("%.2f GB", bytes / 1_073_741_824)
            bytes > 1_048_576 -> String.format("%.2f MB", bytes / 1_048_576)
            bytes > 1024 -> String.format("%.2f KB", bytes / 1024)
            else -> "$bytes B"
        }
    }

    private fun unzipFile(zipFilePath: String, targetPath: String) {
        try {
            ZipFile(zipFilePath).use { zipFile ->
                val entries = zipFile.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory) {
                        val file = File(targetPath)
                        file.parentFile?.mkdirs()

                        zipFile.getInputStream(entry).use { input ->
                            FileOutputStream(file).use { output ->
                                input.copyTo(output)
                            }
                        }

                        try {
                            Files.setPosixFilePermissions(
                                file.toPath(),
                                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
                            )
                        } catch (e: Exception) {
                            //fffffffffff
                        }
                    }
                }
            }

            File(zipFilePath).delete()

            CoroutineScope(Dispatchers.Main).launch {
                unzipLiveData.value = UnzipState(zipFilePath, true, "")
            }

            unzippedFilesCount++
            if (unzippedFilesCount == files.size) {
                CoroutineScope(Dispatchers.Main).launch {
                    allUnzippedLiveData.value = true
                    showCompletionNotification()
                    deleteNotification()
                    clearCacheFolder()
                    stopSelf()
                }
            }

        } catch (e: Exception) {
            CoroutineScope(Dispatchers.Main).launch {
                unzipLiveData.value = UnzipState(zipFilePath, false, "Error unzipping file: ${e.message}")
            }
        }
    }

    private fun clearCacheFolder() {
        val cacheDir = File(baseDownloadPath())
        if (cacheDir.exists() && cacheDir.isDirectory) {
            cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun showCompletionNotification() {
        try {
            NotificationCompat.Builder(this, "download_channel")
                .setSmallIcon(R.drawable.stat_sys_download_done)
                .setContentTitle("Download complete")
                .setContentText("You are ready to play")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
                .also {
                    NotificationManagerCompat.from(this).notify(notificationId + 1, it)
                }
        } catch (_: SecurityException) {
        }
    }

    private fun deleteNotification() {
        notificationManager.cancel(notificationId)
    }

    private fun updateDownloadNotification(state: DownloadState) {
        notificationBuilder
            .setProgress(100, state.progressPercent, false)
            .setContentText("${state.downloadedSize} of ${state.totalSize} · ${state.speed}")

        notificationManager.notify(notificationId, notificationBuilder.build())
    }

    private fun updateUnzipperNotification() {
        notificationBuilder
            .setProgress(100, 100, true)
            .setContentText("Unpacking files…")

        notificationManager.notify(notificationId, notificationBuilder.build())
    }

    private fun createNotificationBuilder(): NotificationCompat.Builder {
        return NotificationCompat.Builder(this, "download_channel")
            .setSmallIcon(R.drawable.stat_sys_download)
            .setContentTitle("Downloading game")
            .setContentText("Downloading files…")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setProgress(100, 0, false)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "download_channel",
            "Downloading game",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Game download progress"
        }
        notificationManager.createNotificationChannel(channel)
    }
}
