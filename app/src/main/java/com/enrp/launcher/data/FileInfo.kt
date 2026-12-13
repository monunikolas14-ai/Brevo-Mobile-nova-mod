package com.enrp.launcher.data

data class FileInfo(
    val filePath: String,
    val hash: Long,
    val fileSize: Long,
    val zipSize: Long
)