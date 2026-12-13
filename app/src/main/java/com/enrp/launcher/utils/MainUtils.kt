package com.enrp.launcher.utils

import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.domain.enums.DownloadType

class MainUtils {
    companion object {
        @JvmStatic
        var usselesTex = mutableListOf(/*".dxt",*/ ".pvr", /*".etc"*/)

        @JvmStatic
        var type = DownloadType.RELOAD_GAME_FILES

        @JvmField
        var FILES_TO_RELOAD: MutableList<FileInfo> = mutableListOf()

        @JvmField
        var LATEST_APK_INFO: LatestVersionInfoDto? = null
    }
}

annotation class LatestVersionInfoDto
