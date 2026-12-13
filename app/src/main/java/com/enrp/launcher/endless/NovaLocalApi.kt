package com.enrp.launcher.endless

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * BREVO MOBILE RP – accounts without any web API.
 *
 * Email + password are saved on the phone (SharedPreferences). When the game connects, the client sends
 * them to the game server (packet 252 / rpc 100, see cpp/multiplayer/nova_auth.cpp) and the gamemode
 * checks / creates the account straight in the MySQL `accounts` table. So the server is the real judge:
 * a wrong password is refused in the game, a new email + character is registered there automatically.
 *
 * Characters (Name_Surname, sex, skin, age, origin) are kept per email on the phone, too.
 */
object NovaLocalApi {

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun app(): Context {
        val c = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as Context
        return c.applicationContext
    }

    private val prefs: SharedPreferences get() = app().getSharedPreferences("nova_accounts", Context.MODE_PRIVATE)

    private val EMAIL = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    private fun check(email: String, password: String): String {
        val e = email.trim().lowercase()
        if (!EMAIL.matches(e)) throw EndlessApi.ApiException("Enter a valid email address.")
        if (password.length < 6 || password.length > 32) throw EndlessApi.ApiException("Password must be 6 to 32 characters.")
        if (password.any { it.code < 33 || it.code > 126 }) throw EndlessApi.ApiException("Use only English letters, numbers and symbols in the password (no spaces).")
        return e
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** new account on this phone; the game server creates it in MySQL on the first join */
    fun register(email: String, password: String): String {
        val e = check(email, password)
        if (prefs.contains("pw_$e")) throw EndlessApi.ApiException("This email is already registered on this phone. Log in instead.")
        prefs.edit().putString("pw_$e", password).putString("h_$e", hash(password)).apply()
        return e
    }

    /**
     * log in: an account known on this phone must match the saved password. An email that is not on this phone yet
     * (new phone / app reinstalled) is accepted and saved – the game server checks the password when you join.
     */
    fun login(email: String, password: String): String {
        val e = check(email, password)
        val h = prefs.getString("h_$e", null)
        if (h != null && h != hash(password)) throw EndlessApi.ApiException("Wrong password.")
        prefs.edit().putString("pw_$e", password).putString("h_$e", hash(password)).apply()
        return e
    }

    fun password(token: String?): String = if (token.isNullOrEmpty()) "" else prefs.getString("pw_${token.lowercase()}", "") ?: ""

    // ---------------------------------------------------------------- characters (per email)

    private fun loadChars(token: String): MutableList<EndlessApi.Character> {
        val out = mutableListOf<EndlessApi.Character>()
        val arr = try { JSONArray(prefs.getString("ch_${token.lowercase()}", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += EndlessApi.Character(o.optString("name"), o.optInt("sex", 1), o.optInt("skin", 78), o.optInt("level", 1),
                o.optLong("cash", EndlessConfig.START_CASH), true, o.optInt("age", 18), o.optInt("origin", 0))
        }
        return out
    }

    private fun saveChars(token: String, list: List<EndlessApi.Character>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(JSONObject().put("name", c.name).put("sex", c.sex).put("skin", c.skin).put("level", c.level)
                .put("cash", c.cash).put("age", c.age).put("origin", c.origin))
        }
        prefs.edit().putString("ch_${token.lowercase()}", arr.toString()).apply()
    }

    fun characters(token: String): List<EndlessApi.Character> = loadChars(token)

    fun character(token: String?, name: String?): EndlessApi.Character? =
        if (token.isNullOrEmpty() || name.isNullOrEmpty()) null else loadChars(token).firstOrNull { it.name.equals(name, true) }

    fun createCharacter(token: String, name: String, sex: Int, skin: Int, age: Int, origin: Int) {
        val list = loadChars(token)
        if (list.any { it.name.equals(name, true) }) throw EndlessApi.ApiException("You already have this character.")
        if (list.size >= EndlessConfig.MAX_CHARACTERS) throw EndlessApi.ApiException("Character limit reached.")
        list += EndlessApi.Character(name, sex, skin, 1, EndlessConfig.START_CASH, true, age, origin)
        saveChars(token, list)
    }

    fun deleteCharacter(token: String, name: String) {
        saveChars(token, loadChars(token).filterNot { it.name.equals(name, true) })
    }

    /** every spawn place is decided by the gamemode */
    fun spawnOptions(): EndlessApi.SpawnOptions = EndlessApi.SpawnOptions(BooleanArray(7), 0, false)

    /** live player count straight from the game server (SA-MP query, UDP) */
    fun servers(): List<EndlessApi.ServerStatus> = EndlessConfig.SERVERS.map { s ->
        val q = try { com.enrp.launcher.ui.SampQuery.query(s.ip, s.port) } catch (_: Throwable) { null }
        if (q != null) EndlessApi.ServerStatus(s.id, q.players, q.maxPlayers, true) else EndlessApi.ServerStatus(s.id, 0, 0, false)
    }
}
