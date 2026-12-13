package com.enrp.launcher.web

import com.enrp.launcher.data.GameFileInfo
import com.enrp.launcher.data.LastApkFileInfo
import com.enrp.launcher.data.ServerInfo
import retrofit2.Call
import retrofit2.http.GET

interface LauncherApi {
    @GET("/web/api/info/apk/last_apk_file_info.json")
    fun getLastApkInfo(): Call<LastApkFileInfo>

    @GET("/web/api/info/game/last_game_info.json")
    fun getLastGameInfo(): Call<GameFileInfo>

    @GET("/web/api/info/game/server_info_test.json")
    fun getServersInfo(): Call<List<ServerInfo>>
}