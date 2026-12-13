package com.enrp.launcher.model

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.enrp.launcher.data.DownloadState
import com.enrp.launcher.data.FileInfo
import com.enrp.launcher.data.UnzipState
import com.enrp.launcher.service.FileDownloadService
import com.enrp.launcher.utils.toStringJson

object ObjectFileDownloader {

    private val downloadLiveData = MutableLiveData<DownloadState>()
    private val unzipLiveData = MutableLiveData<UnzipState>()
    private val allDownloadedLiveData = MutableLiveData<Boolean>()
    private val allUnzippedLiveData = MutableLiveData<Boolean>()

    val downloadState: LiveData<DownloadState> = downloadLiveData
    val unzipState: LiveData<UnzipState> = unzipLiveData
    val allDownloadedState: LiveData<Boolean> = allDownloadedLiveData
    val allUnzippedState: LiveData<Boolean> = allUnzippedLiveData

    private var downloadService: FileDownloadService? = null
    private var isBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            downloadService = (binder as FileDownloadService.LocalBinder).getService()
            isBound = true

            downloadService?.downloadState?.observeForever { state ->
                downloadLiveData.postValue(state)
            }

            downloadService?.unzipState?.observeForever { state ->
                unzipLiveData.postValue(state)
            }

            downloadService?.allDownloadedState?.observeForever { bool ->
                if (bool == true) {
                    initiateFileUnzipper()
                }
                allDownloadedLiveData.postValue(bool)
            }

            downloadService?.allUnzippedState?.observeForever { bool ->
                allUnzippedLiveData.postValue(bool)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            downloadService = null
            isBound = false
        }
    }

    /** ENDLESS: clear results of a previous run so old "finished" values don't fire again. */
    fun reset() {
        allDownloadedLiveData.value = false
        allUnzippedLiveData.value = false
    }

    fun startService(context: Context, files: List<FileInfo>, apiUrl: String) {
        val intent = Intent(context, FileDownloadService::class.java)
        intent.putExtra("apiUrl", apiUrl)
        intent.putExtra("files", files.toStringJson())
        context.startService(intent)
    }

    fun bindService(context: Context) {
        if (isBound) return
        context.bindService(Intent(context, FileDownloadService::class.java), serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun unbindService(context: Context) {
        if (isBound) {
            // ENRP FIX: IllegalArgumentException "Service not registered" if another screen bound it
            try { context.unbindService(serviceConnection) } catch (e: Exception) { }
            isBound = false
        }
    }

    fun initiateFileUnzipper() {
        downloadService?.startUnzipProcess()
    }

    fun getService(): FileDownloadService? = downloadService
}