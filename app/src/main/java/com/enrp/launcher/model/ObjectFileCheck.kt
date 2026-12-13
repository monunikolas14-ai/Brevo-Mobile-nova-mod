package com.enrp.launcher.model

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.enrp.launcher.service.FileCheckService
import com.enrp.launcher.utils.GpuInfoUtil

object ObjectFileCheck {

    private val checkLiveData = MutableLiveData<Boolean>()
    val checkState: LiveData<Boolean> = checkLiveData

    private var checkService: FileCheckService? = null
    private var isBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            checkService = (binder as FileCheckService.LocalBinder).getService()
            isBound = true

            checkService?.checkState?.observeForever { bool ->
                checkLiveData.postValue(bool)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            checkService = null
            isBound = false
        }
    }

    fun startService(context: Context) {
        val intent = Intent(context, FileCheckService::class.java)
        intent.putExtra("preferredTextureFormat", GpuInfoUtil.getGpuTextureFormat())
        context.startService(intent)
    }

    fun bindService(context: Context) {
        if (isBound) return
        context.bindService(Intent(context, FileCheckService::class.java), serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun unbindService(context: Context) {
        if (isBound) {
            context.unbindService(serviceConnection)
            isBound = false
        }
    }

    fun getService(): FileCheckService? = checkService
}