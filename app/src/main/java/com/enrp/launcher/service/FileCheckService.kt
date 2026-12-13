package com.enrp.launcher.service

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.storage.Storage
import com.enrp.launcher.utils.CalculateHash
import kotlinx.coroutines.*
import java.io.File
import java.util.*

class FileCheckService : Service() {

    private val checkLiveData = MutableLiveData<Boolean>()
    val checkState: LiveData<Boolean> = checkLiveData

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): FileCheckService = this@FileCheckService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        clearPreviousResults()
        val preferredTextureFormat = intent?.getStringExtra("preferredTextureFormat") ?: ""
        startFileCheck(preferredTextureFormat)
        return START_STICKY
    }

    private fun clearPreviousResults() {
        Storage.clearDownloadFiles(this)
    }

    private fun startFileCheck(preferredTextureFormat: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val startTime = System.currentTimeMillis()
            val filesToDownload = checkFiles(preferredTextureFormat)
            val endTime = System.currentTimeMillis()
            val duration = (endTime - startTime) / 1000.0
            Log.d("FileCheckService", "Проверка всех файлов завершена за $duration секунд.")

            saveCheckResult(filesToDownload)

            withContext(Dispatchers.Main) {
                checkLiveData.value = true
            }

            stopSelf()
        }
    }

    private suspend fun checkFiles(preferredTextureFormat: String): List<FileInfo> {
        return withContext(Dispatchers.IO) {
            val gameFileInfo = Storage.getGameFileInfo(this@FileCheckService)
            val filesToDownload = mutableListOf<FileInfo>()
            val externalFilesDir = getExternalFilesDir(null)?.toString() ?: return@withContext emptyList()

            val existingFiles = File(externalFilesDir).walkTopDown().toList()

            for (fileInfo in gameFileInfo.files) {
                val filePathWithoutZip = fileInfo.filePath.removeSuffix(".zip").lowercase(Locale.ROOT)
                val fullPath = "$externalFilesDir/$filePathWithoutZip"

                // ENDLESS: user-editable files (settings.ini etc.) are only downloaded when missing
                if (filePathWithoutZip in NOT_CHECK_BY_HASH_FILES) {
                    if (!File(fullPath).exists()) filesToDownload.add(fileInfo)
                    continue
                }
                if (!isFormatMatched(fileInfo.filePath, preferredTextureFormat)) continue

                val file = File(fullPath)

                if (file.exists()) {
                    if (fileInfo.filePath !in NOT_REPEAT_DOWNLOADS_FILES) {
                        val hash = CalculateHash.calculateAdler32Hash(file)
                        if (hash != fileInfo.hash) {
                            Log.d("FileCheckService", "Файл ${file.name} не соответствует хэшу или ошибка чтения, добавление к загрузке и удаление старого файла.")
                            filesToDownload.add(fileInfo)
                            file.delete()
                        } else {
                            Log.d("FileCheckService", "Файл ${file.name} соответствует хэшу.")
                        }
                    }
                } else {
                    Log.d("FileCheckService", "Файл не найден: ${file.name}, добавление к загрузке.")
                    filesToDownload.add(fileInfo)
                }
            }

            val expectedPaths = gameFileInfo.files.map {
                "$externalFilesDir/${it.filePath.removeSuffix(".zip")}".lowercase(Locale.ROOT)
            }

            val extraFiles = existingFiles.filter { file ->
                file.isFile &&
                        file.path.removePrefix("$externalFilesDir/").lowercase(Locale.ROOT) !in NOT_CHECK_BY_HASH_FILES &&
                        file.path.lowercase(Locale.ROOT) !in expectedPaths
            }

            extraFiles.forEach { file ->
                Log.d("FileCheckService", "Файл ${file.name} не указан в fileInfoList, удаление.")
                file.delete()
            }

            filesToDownload
        }
    }

    private fun isFormatMatched(fileName: String, preferredFormat: String): Boolean {
        val format = when {
            fileName.contains(".dxt.") -> "dxt"
            fileName.contains(".pvr.") -> "pvr"
            fileName.contains(".etc.") -> "etc"
            else -> return true
        }
        return format == preferredFormat
    }

    private fun saveCheckResult(filesToDownload: List<FileInfo>) {
        Storage.saveDownloadFiles(this, filesToDownload)
    }

    companion object {
        private val NOT_CHECK_BY_HASH_FILES = listOf(
            "GTASAMP10.b", "logcat.txt", "SAMP/settings.ini",
            "Adjustable.cfg", "gtasatelem.set", "CINFO.BIN",
            "models/MINFO.BIN"
        ).map { it.lowercase(Locale.ROOT) }

        private val NOT_REPEAT_DOWNLOADS_FILES = listOf("gta_sa.set").map { it.lowercase(Locale.ROOT) }
    }
}