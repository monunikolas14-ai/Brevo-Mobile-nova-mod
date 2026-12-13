package com.enrp.launcher.web

data class BaseModel<T>(
    val status: String,
    val cause: String,
    val body: T?
)