package com.enrp.launcher.utils

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.zip.Adler32
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream

object CalculateHash {

    fun calculateAdler32Hash(file: File): Long {
        return try {
            val adler32 = Adler32()
            val buffer = ByteArray(4096)
            FileInputStream(file).use { fis ->
                CheckedInputStream(fis, adler32).use { cis ->
                    while (cis.read(buffer) != -1) {
                       //ya natular
                    }
                }
            }
            adler32.value
        } catch (e: FileNotFoundException) {
            Log.e("FileCheckService", "Файл не найден: ${file.path}", e)
            -1L
        } catch (e: IOException) {
            Log.e("FileCheckService", "Ошибка чтения файла: ${file.path}", e)
            -1L
        }
    }

    private fun calculateCRC32Hash(file: File): String {
        val crc32 = CRC32()
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(1024)
            var bytesRead = fis.read(buffer)
            while (bytesRead != -1) {
                crc32.update(buffer, 0, bytesRead)
                bytesRead = fis.read(buffer)
            }
        }
        return crc32.value.toString(16)
    }

    fun getApkCRC32Hash(context: Context): String {
        return calculateCRC32Hash(File(context.packageCodePath))
    }

    fun getLastModified(fileName: String) {
        val file = File(fileName)
        val lastModified = SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(Date(file.lastModified()))
        println("Last modified: $lastModified")
    }
}