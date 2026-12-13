package com.enrp.launcher.web.download

import android.content.Context
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class FileDownloader(
    private val context: Context,
    private val url: String,
    private val filePath: String,
    private val onUpdate: (DownloadUpdate) -> Unit,
    private val onComplete: () -> Unit
) {

    fun downloadFile(): Job {
        return CoroutineScope(Dispatchers.IO).launch {
            createDirectoriesIfNotExist(filePath)

            var urlConnection: HttpURLConnection? = null
            var inputStream: InputStream? = null
            var outputStream: FileOutputStream? = null

            try {
                urlConnection = URL(url).openConnection() as HttpURLConnection
                urlConnection.connectTimeout = 10000
                urlConnection.readTimeout = 30000
                urlConnection.connect()

                val fileSize = urlConnection.contentLength
                inputStream = urlConnection.inputStream

                val file = File(filePath)
                outputStream = FileOutputStream(file)

                val buffer = ByteArray(8192)
                var bytesRead: Int
                var totalBytesRead = 0L
                var lastUpdateTime = System.currentTimeMillis()

                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    outputStream.write(buffer, 0, bytesRead)
                    totalBytesRead += bytesRead

                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastUpdateTime > 500) {
                        val timeDiff = currentTime - lastUpdateTime
                        val downloadSpeed = if (timeDiff > 0) {
                            (bytesRead * 1000) / timeDiff
                        } else 0L

                        withContext(Dispatchers.Main) {
                            onUpdate(DownloadUpdate(totalBytesRead, fileSize, downloadSpeed))
                        }

                        lastUpdateTime = currentTime
                    }
                }

                withContext(Dispatchers.Main) {
                    onComplete()
                }

            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                inputStream?.close()
                outputStream?.close()
                urlConnection?.disconnect()
            }
        }
    }

    private fun createDirectoriesIfNotExist(filePath: String) {
        File(filePath).parentFile?.mkdirs()
    }
}