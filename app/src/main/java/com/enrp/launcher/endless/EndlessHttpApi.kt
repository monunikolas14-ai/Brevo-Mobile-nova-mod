package com.enrp.launcher.endless

import org.json.JSONArray
import org.json.JSONObject

/**
 * Talks to the ENDLESS web API (server/endless-api). The database login lives ONLY on that server.
 * Same request shape as before: POST {"action": ..., ...} -> {"ok": true, "data": ...}.
 * All functions block: call them from Dispatchers.IO (EndlessApi does this).
 *
 * ENDLESS (optimisation): uses the shared, pooled [EndlessHttp] client instead of a new HttpURLConnection per call,
 * retries read-only calls once on a network hiccup, and now covers every operation the launcher has
 * (delete character, player reports, age/origin) – before, those only worked in direct-MySQL mode.
 */
internal object EndlessHttpApi {

    private fun call(action: String, vararg params: Pair<String, Any?>, retries: Int = 0): Any? {
        val url = EndlessConfig.API_URL
        if (url.isBlank() || url.contains("YOUR"))
            throw EndlessApi.ApiException("The game service is not available right now. Please try again later.")
        val body = JSONObject().put("action", action)
        for ((k, v) in params) body.put(k, v)   // null = key left out (same as before)
        return try {
            EndlessHttp.postJson(url, body, retries)
        } catch (e: EndlessHttp.HttpFail) {
            throw EndlessApi.ApiException(e.message ?: "Connection problem. Check your internet.")
        }
    }

    fun register(email: String, password: String): String =
        call("register", "email" to email, "password" to password) as? String
            ?: throw EndlessApi.ApiException("Unexpected answer from the server. Try again.")

    fun login(email: String, password: String): String =
        call("login", "email" to email, "password" to password) as? String
            ?: throw EndlessApi.ApiException("Unexpected answer from the server. Try again.")

    /** invalidates the token on the server (best effort) */
    fun logout(token: String) { call("logout", "token" to token) }

    /**
     * ENRP FIX (kept): both answer shapes are accepted, rows with a missing name are skipped (not the whole list),
     * and an unknown answer is shown as an error instead of "no characters".
     */
    fun characters(token: String): List<EndlessApi.Character> {
        val data = call("characters", "token" to token, retries = 1)
        val a: JSONArray = when (data) {
            is JSONArray -> data
            is JSONObject -> data.optJSONArray("characters") ?: data.optJSONArray("list")
                ?: data.optJSONArray("rows") ?: JSONArray()
            null -> JSONArray()
            else -> throw EndlessApi.ApiException("Could not read your characters. Please try again.")
        }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").ifEmpty { o.optString("Name") }
            if (name.isEmpty() || name == "null") return@mapNotNull null
            EndlessApi.Character(
                name,
                o.optInt("sex", o.optInt("pSex", 1)),
                o.optInt("skin", o.optInt("Skin", 0)),
                o.optInt("level", o.optInt("Level", 1)),
                o.optLong("cash", o.optLong("Cash", EndlessConfig.START_CASH)),
                o.optBoolean("registered"),
                o.optInt("age", 18),
                o.optInt("origin", 0)
            )
        }
    }

    fun createCharacter(token: String, name: String, sex: Int, skin: Int, age: Int, origin: Int) {
        call("create_character", "token" to token, "name" to name, "sex" to sex, "skin" to skin, "age" to age, "origin" to origin)
    }

    fun deleteCharacter(token: String, name: String) {
        call("delete_character", "token" to token, "name" to name)
    }

    /** [ipGuess] is optional: the API records the address the request came from (it only falls back to the guess on IPv6). */
    fun play(token: String, name: String, ipGuess: String?, spawnChoice: Int) {
        // safe to repeat (it only moves the launch window forward)
        call("play", "token" to token, "name" to name, "ip" to (ipGuess ?: ""), "spawn" to spawnChoice, retries = 1)
    }

    fun spawnOptions(token: String, name: String): EndlessApi.SpawnOptions {
        val o = call("spawn_options", "token" to token, "name" to name, retries = 1) as? JSONObject
            ?: throw EndlessApi.ApiException("Could not read your spawn points.")
        val a = o.optJSONArray("available") ?: JSONArray()
        val open = BooleanArray(7) { i -> i < a.length() && a.optBoolean(i) }
        return EndlessApi.SpawnOptions(open, o.optLong("coins"), o.optBoolean("jailed"))
    }

    fun servers(): List<EndlessApi.ServerStatus> {
        val a = call("servers", retries = 1) as? JSONArray ?: JSONArray()
        val byId = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.associateBy { it.optInt("id") }
        return EndlessConfig.SERVERS.map { s ->
            val o = byId[s.id]
            EndlessApi.ServerStatus(s.id, o?.optInt("online") ?: 0, o?.optInt("max") ?: 0, o?.optBoolean("up") ?: false)
        }
    }

    fun createReport(token: String, serverId: Int, reporter: String, violator: String, rule: String,
                     description: String, proof: String): Int {
        val r = call("create_report", "token" to token, "server_id" to serverId, "reporter" to reporter, "violator" to violator,
            "rule" to rule, "description" to description, "proof" to proof)
        return (r as? Number)?.toInt() ?: 0
    }

    fun myReports(token: String): List<EndlessApi.Report> {
        val a = call("my_reports", "token" to token, retries = 1) as? JSONArray ?: JSONArray()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            EndlessApi.Report(o.optInt("id"), o.optString("reporter"), o.optString("violator"), o.optString("rule"),
                o.optString("description"), o.optString("proof"), o.optInt("status"), o.optString("punishment"),
                o.optString("answer"), o.optString("admin"), o.optLong("created_at"))
        }
    }
}
