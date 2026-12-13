package com.enrp.launcher.web

import retrofit2.Call
import retrofit2.http.GET
import retrofit2.http.Query

interface DonateApi {
    @GET("/web/api/get/multiplier.php")
    fun getMultiplier(): Call<BaseModel<DonationMultiplier>>

    @GET("/web/api/get/bonus-info.php")
    fun getBonusInfo(@Query("amount") amount: Int): Call<BaseModel<DonationBonus>>
}