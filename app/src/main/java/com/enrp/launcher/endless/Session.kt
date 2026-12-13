package com.enrp.launcher.endless

import android.content.Context

/** Small persisted state for the launcher (SharedPreferences). */
class Session(context: Context) {
    private val prefs = context.getSharedPreferences("endless_session", Context.MODE_PRIVATE)

    var privacyAccepted: Boolean
        get() = prefs.getBoolean("privacy_v1", false)
        set(v) = prefs.edit().putBoolean("privacy_v1", v).apply()

    var token: String?
        get() = prefs.getString("token", null)
        set(v) = prefs.edit().putString("token", v).apply()

    var email: String?
        get() = prefs.getString("email", null)
        set(v) = prefs.edit().putString("email", v).apply()

    var serverId: Int
        get() = prefs.getInt("server_id", EndlessConfig.SERVERS.first().id)
        set(v) = prefs.edit().putInt("server_id", v).apply()

    var characterName: String?
        get() = prefs.getString("character", null)
        set(v) = prefs.edit().putString("character", v).apply()

    /** spawn point picked in SpawnActivity for the next game start (EndlessApi.SPAWN_*, 0 = server decides) */
    var spawnChoice: Int
        get() = prefs.getInt("spawn_choice", 0)
        set(v) = prefs.edit().putInt("spawn_choice", v).apply()

    /** true once a full cache was installed at least once → later downloads are shown as "update". */
    var cacheInstalled: Boolean
        get() = prefs.getBoolean("cache_installed", false)
        set(v) = prefs.edit().putBoolean("cache_installed", v).apply()

    /** CACHE_VERSION of the cache installed on this phone (0 = unknown / old launcher). */
    var cacheVersion: Int
        get() = prefs.getInt("cache_version", 0)
        set(v) = prefs.edit().putInt("cache_version", v).apply()

    /** ENDLESS: the host's answer for cache.zip (size|ETag|Last-Modified) at the last install / update check. */
    var cacheStamp: String?
        get() = prefs.getString("cache_stamp", null)
        set(v) = prefs.edit().putString("cache_stamp", v).apply()

    /** ENRP: true while the cache is being unpacked / checked. Still true at the next start = unpack was
     *  interrupted or failed -> do it again (the downloaded zip is reused if it is still there). */
    var unpackPending: Boolean
        get() = prefs.getBoolean("unpack_pending", false)
        set(v) = prefs.edit().putBoolean("unpack_pending", v).apply()

    val isLoggedIn: Boolean get() = !token.isNullOrEmpty()

    fun server(): EndlessConfig.Server =
        EndlessConfig.SERVERS.firstOrNull { it.id == serverId && !it.comingSoon }
            ?: EndlessConfig.SERVERS.firstOrNull { !it.comingSoon } ?: EndlessConfig.SERVERS.first()

    /** ENDLESS: "Remember me" on the log-in screen. false = signed out again when the app is started next time. */
    var rememberMe: Boolean
        get() = prefs.getBoolean("remember_me", true)
        set(v) = prefs.edit().putBoolean("remember_me", v).apply()

    /** ENDLESS: when the auto-login window was last opened (LoadGameActivity) – Samp.kt skips a refresh while it is fresh */
    var launchTicketAt: Long
        get() = prefs.getLong("launch_ticket_at", 0L)
        set(v) = prefs.edit().putLong("launch_ticket_at", v).apply()

    var launchTicketName: String?
        get() = prefs.getString("launch_ticket_name", null)
        set(v) = prefs.edit().putString("launch_ticket_name", v).apply()

    fun logout() {
        val old = token
        prefs.edit().remove("token").remove("character").remove("launch_ticket_at").remove("launch_ticket_name").apply()
        EndlessApi.logout(old)   // ENDLESS: token is also invalidated on the server (background, never blocks)
    }
}
