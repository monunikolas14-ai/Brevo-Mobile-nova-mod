package com.enrp.launcher.web.download

data class DownloadUpdate(
    val totalBytesRead: Long,
    val fileSize: Int,
    val downloadSpeed: Long
)