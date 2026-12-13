package com.enrp.launcher.tack

import android.app.Activity
import android.content.Context
import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.utils.MainUtils
import java.io.File
import java.io.FileInputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.util.zip.Adler32
import java.util.zip.CheckedInputStream

data class GameFileInfoDto(
    val files: MutableList<FileInfo> = mutableListOf()
) : Serializable

object CacheChecker {
    private val NOT_CHECK_BY_HASH_FILES = setOf(
        "gta_sa.set",
        "GTASAMP10.b",
        "SAMP/settings.ini",
        "Adjustable.cfg",
        "gtasatelem.set"
    )

    private const val CACHE_FILE_NAME = "last_files.dat"

    fun setFilesList(context: Context, gameFileInfoDto: GameFileInfoDto) {
        val iterator = gameFileInfoDto.files.iterator()

        while (iterator.hasNext()) {
            val file = iterator.next()
            val filePath = getFilePath(file)

            for (ext in MainUtils.usselesTex) {
                if (filePath.contains(ext)) {
                    println("Удаление файла: $filePath")
                    iterator.remove() 
                }
            }
        }

        try {
            val fileOutputStream = context.openFileOutput(CACHE_FILE_NAME, Context.MODE_PRIVATE)
            val objectOutputStream = ObjectOutputStream(fileOutputStream)
            objectOutputStream.writeObject(gameFileInfoDto)
            objectOutputStream.close()
            fileOutputStream.close()
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    @JvmStatic
    fun getFilesList(context: Context): GameFileInfoDto {
        return try {
            val fileInputStream = context.openFileInput(CACHE_FILE_NAME)
            val objectInputStream = ObjectInputStream(fileInputStream)
            val files = objectInputStream.readObject() as GameFileInfoDto
            objectInputStream.close()
            fileInputStream.close()
            files
        } catch (ex: Exception) {
            ex.printStackTrace()
            GameFileInfoDto()
        }
    }

    @JvmStatic
    fun isGameCacheValid(activity: Activity): Boolean {
        return getInvalidFilesList(activity).isEmpty()
    }

    @JvmStatic
    fun getInvalidFilesList(activity: Activity): MutableList<FileInfo> {
        val filesToReload: MutableList<FileInfo> = mutableListOf()
        val externalFilesDir = activity.getExternalFilesDir(null) ?: return filesToReload
        val allFiles = getFilesList(activity).files

        for (file in allFiles) {
            val filePath = getFilePath(file)
            val localFile = File(externalFilesDir, filePath)

            if (!localFile.exists()) {
                filesToReload.add(file)
                continue
            }

            if (filePath !in NOT_CHECK_BY_HASH_FILES) {
                val hash = calculateAdler32Checksum(localFile)
                val fileHash = getFileHash(file)

                if (hash != fileHash)
                    filesToReload.add(file)
            }
        }

        return filesToReload
    }

    private fun getFilePath(fileInfo: FileInfo): String {
        return try {
            val pathField = fileInfo.javaClass.getDeclaredField("path")
            pathField.isAccessible = true
            pathField.get(fileInfo) as? String ?: ""
        } catch (e: NoSuchFieldException) {
            try {
                val getPathMethod = fileInfo.javaClass.getMethod("getPath")
                getPathMethod.invoke(fileInfo) as? String ?: ""
            } catch (e: Exception) {
                fileInfo.toString()
            }
        } catch (e: Exception) {
            ""
        }
    }

    private fun getFileHash(fileInfo: FileInfo): Long {
        return try {
            val hashField = fileInfo.javaClass.getDeclaredField("hash")
            hashField.isAccessible = true
            hashField.get(fileInfo) as? Long ?: -1
        } catch (e: NoSuchFieldException) {
            try {
                val getHashMethod = fileInfo.javaClass.getMethod("getHash")
                getHashMethod.invoke(fileInfo) as? Long ?: -1
            } catch (e: Exception) {
                -1
            }
        } catch (e: Exception) {
            -1
        }
    }

    private fun calculateAdler32Checksum(file: File): Long {
        return try {
            val adler32 = Adler32()
            val buffer = ByteArray(4096)

            FileInputStream(file).use { inputStream ->
                val checkedInputStream = CheckedInputStream(inputStream, adler32)
                while (checkedInputStream.read(buffer) != -1) {
                }
                checkedInputStream.checksum.value
            }
        } catch (e: Exception) {
            -1
        }
    }
}