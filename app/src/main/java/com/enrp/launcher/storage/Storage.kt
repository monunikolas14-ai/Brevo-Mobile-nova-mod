package com.enrp.launcher.storage

import android.content.Context
import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.data.GameFileInfo
import com.enrp.launcher.data.ServerInfo
import com.enrp.launcher.utils.toListModel
import com.enrp.launcher.utils.toModel
import com.enrp.launcher.utils.toStringJson

object Storage {

    fun saveServersInfo(context: Context, list: List<ServerInfo>) {
        context.getSharedPreferences("servers_info", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("servers", list.toStringJson())
            .apply()
    }

    fun saveServerConnect(context: Context, id: Int) {
        context.getSharedPreferences("server_id", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putInt("nikitaLoh", id)
            .apply()
    }

    fun getServerId(context: Context): Int {
        return context.getSharedPreferences("server_id", Context.MODE_PRIVATE)
            .getInt("nikitaLoh", 0)
    }

    fun getServersInfo(context: Context): List<ServerInfo>? {
        val serversJson = context.getSharedPreferences("servers_info", Context.MODE_PRIVATE)
            .getString("servers", null) ?: return null
        return serversJson.toListModel(ServerInfo::class.java)
    }

    fun saveGameFileInfo(context: Context, gameFileInfo: GameFileInfo) {
        context.getSharedPreferences("game_files", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("files", gameFileInfo.toStringJson())
            .apply()
    }

    fun getGameFileInfo(context: Context): GameFileInfo {
        val filesJson = context.getSharedPreferences("game_files", Context.MODE_PRIVATE)
            .getString("files", null)

        return if (filesJson != null) {
            filesJson.toModel(GameFileInfo::class.java) ?: GameFileInfo()
        } else {
            GameFileInfo()
        }
    }

    fun saveDownloadFiles(context: Context, filesToDownload: List<FileInfo>) {
        context.getSharedPreferences("FileCheckPrefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("filesToDownload", filesToDownload.toStringJson())
            .putBoolean("filesCheckEnd", true)
            .apply()
    }

    fun clearDownloadFiles(context: Context) {
        context.getSharedPreferences("FileCheckPrefs", Context.MODE_PRIVATE)
            .edit()
            .remove("filesToDownload")
            .remove("filesCheckEnd")
            .apply()
    }

    fun getFilesCheck(context: Context): Boolean {
        return context.getSharedPreferences("FileCheckPrefs", Context.MODE_PRIVATE)
            .getBoolean("filesCheckEnd", false)
    }

    fun getDownloadFiles(context: Context): List<FileInfo> {
        val filesJson = context.getSharedPreferences("FileCheckPrefs", Context.MODE_PRIVATE)
            .getString("filesToDownload", null)

        return if (filesJson != null) {
            filesJson.toListModel(FileInfo::class.java) ?: emptyList()
        } else {
            emptyList()
        }
    }
}