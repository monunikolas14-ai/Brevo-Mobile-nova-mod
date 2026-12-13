package com.enrp.launcher.data

data class DownloadState(
    val currentFile: String,
    val speed: String,
    val downloadedSize: String,
    val totalSize: String,
    val progressPercent: Int,
    val errorMessage: String? = null
) {
    //Yuki femboy <3
}