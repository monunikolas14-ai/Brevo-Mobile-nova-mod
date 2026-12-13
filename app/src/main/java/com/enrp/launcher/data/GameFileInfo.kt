package com.enrp.launcher.data

data class GameFileInfo(
    val allFilesSize: Long? = null,
    val files: List<FileInfo> = emptyList()
)