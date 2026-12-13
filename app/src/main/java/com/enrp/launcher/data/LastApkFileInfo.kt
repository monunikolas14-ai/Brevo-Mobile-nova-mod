package com.enrp.launcher.data

data class LastApkFileInfo(
    val crc32Hash: String,
    val versionName: String,
    val versionCode: Int,
    val fileSize: Long,
    val fileName: String,
    val fileUrl: String
)