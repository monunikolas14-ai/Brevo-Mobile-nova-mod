package com.enrp.launcher.utils

import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.JsonSyntaxException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.lang.reflect.Type

inline fun <reified T> String.toListModel(): List<T> {
    if (!isJsonValid()) return emptyList()

    val jsonArray = GsonStore.gson.fromJson(this, JsonElement::class.java).asJsonArray
    return jsonArray.map { GsonStore.gson.fromJson(it, T::class.java) }
}

fun <T> String.toListModel(clazz: Class<T>): List<T> {
    if (!isJsonValid()) return emptyList()

    val jsonArray = GsonStore.gson.fromJson(this, JsonElement::class.java).asJsonArray
    return jsonArray.map { GsonStore.gson.fromJson(it, clazz) }
}

fun <T> String.fromJsonToMap(type: Type): T {
    return GsonStore.gson.fromJson(this, type)
}

fun <T> String.toModel(clazz: Class<T>): T {
    if (!isJsonValid()) {
        throw JsonParseException("Json is not valid")
    }
    return GsonStore.gson.fromJson(this, clazz)
}

inline fun <reified T> String.toModel(): T {
    if (!isJsonValid()) {
        throw JsonParseException("Json is not valid")
    }
    return GsonStore.gson.fromJson(this, T::class.java)
}

fun String.isJsonValid(): Boolean {
    return try {
        try {
            JSONObject(this)
            true
        } catch (e: JsonSyntaxException) {
            false
        } catch (e: JSONException) {
            JSONArray(this)
            true
        }
    } catch (e: JSONException) {
        false
    }
}

fun Any.toStringJson(): String {
    return GsonStore.gson.toJson(this)
}