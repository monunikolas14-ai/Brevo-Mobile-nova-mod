package com.enrp.launcher.endless

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Everything the launcher needs (accounts, characters, auto-login window, server status, reports) goes through
 * the ENDLESS web API (EndlessHttpApi -> server/endless-api). The app does not know the database login.
 * (Debug builds can still use direct MySQL – EndlessDirectDb – when endless-db.properties enables it.)
 * All functions are suspend and run the network work on Dispatchers.IO.
 *
 * ENDLESS (performance):
 *  - identical requests that are already running are shared instead of sent twice (single-flight)
 *  - characters / spawn points / server status are cached for a short time, so screens open instantly and
 *    are refreshed in the background
 *  - PLAY no longer waits for public-IP lookups (up to 3 x 7 s before). force.pwn only logs launch_ip, and the
 *    API records the address it sees itself. Direct-DB debug mode uses a guess prefetched in the background.
 */
object EndlessApi {

    class ApiException(message: String) : Exception(message)

    data class Character(
        val name: String,
        val sex: Int,        // 1 = male, 2 = female (same as force.pwn)
        val skin: Int,
        val level: Int,
        val cash: Long,
        val registered: Boolean,
        val age: Int = 18,      // ENDLESS: picked on the create screen
        val origin: Int = 0     // ENDLESS: index in ORIGINS (1-based, 0 = not set)
    )

    /** ENDLESS: launcher player report. status 0 = pending, 1 = accepted, 2 = rejected */
    data class Report(
        val id: Int, val reporter: String, val violator: String, val rule: String, val description: String,
        val proof: String, val status: Int, val punishment: String, val answer: String, val admin: String,
        val createdAt: Long
    )

    /** ENDLESS: origins on the create screen; the 1-based index is stored (force.pwn: pNational) */
    val ORIGINS = listOf("America", "Italy", "Germany", "Spain", "France", "Russia", "China", "Japan", "India", "Africa")
    fun originName(i: Int): String = ORIGINS.getOrNull(i - 1) ?: "—"

    // spawn point ids – the same numbers are used by force.pwn (SPAWN_SEL_*)
    const val SPAWN_FACTION = 1
    const val SPAWN_STATION = 2
    const val SPAWN_EXIT = 3
    const val SPAWN_APARTMENT = 4
    const val SPAWN_HOUSE = 5
    const val SPAWN_FAMILY = 6

    /** available[id] for ids 1..6; jailed players always spawn in jail */
    class SpawnOptions(val available: BooleanArray, val coins: Long, val jailed: Boolean)

    data class ServerStatus(val id: Int, val online: Int, val max: Int, val up: Boolean)

    /** true = talk to MySQL directly (debug only, EndlessDirectDb), false = use the web API (EndlessHttpApi). */
    private val useDb get() = EndlessConfig.USE_DIRECT_DB

    /** app-wide background scope: prefetches and shared requests survive a screen change (no Activity leak) */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ------------------------------------------------------------------ single-flight + small caches

    private val inflight = ConcurrentHashMap<String, Deferred<Any?>>()

    /** runs [block] once per [key] at a time; callers that arrive meanwhile wait for the same answer */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> shared(key: String, block: () -> T): T {
        val mine = scope.async(start = CoroutineStart.LAZY) { io { block() } as Any? }
        val d = inflight.putIfAbsent(key, mine) ?: mine
        if (d === mine) {
            mine.invokeOnCompletion { inflight.remove(key, mine) }
            mine.start()
        } else mine.cancel()
        return d.await() as T
    }

    private class Cached<T>(val at: Long, val value: T)
    private val charCache = ConcurrentHashMap<String, Cached<List<Character>>>()
    private val spawnCache = ConcurrentHashMap<String, Cached<SpawnOptions>>()
    @Volatile private var serverCache: Cached<List<ServerStatus>>? = null

    private const val CHAR_TTL = 20_000L
    private const val SPAWN_TTL = 30_000L
    private const val SERVER_TTL = 10_000L
    private fun fresh(c: Cached<*>?, ttl: Long) = c != null && System.currentTimeMillis() - c.at < ttl

    /** last known character list of this account (any age) – to draw the screen at once */
    fun cachedCharacters(token: String): List<Character>? = charCache[token]?.value

    /** forget everything cached for the signed-in account (log out / other account) */
    fun clearCache() { charCache.clear(); spawnCache.clear() }

    // ------------------------------------------------------------------ accounts

    suspend fun register(email: String, password: String): String =
        io { if (useDb) EndlessDirectDb.register(email, password) else NovaLocalApi.register(email, password) }
            .also { clearCache() }

    suspend fun login(email: String, password: String): String =
        io { if (useDb) EndlessDirectDb.login(email, password) else NovaLocalApi.login(email, password) }
            .also { clearCache() }

    /** best effort: invalidates the token on the server. Never blocks the UI, never throws. */
    fun logout(token: String?) {
        clearCache()
        if (token.isNullOrEmpty() || useDb) return
        return  // BREVO: nothing to tell a server
    }

    /** warms the character cache right after sign-in / on the home screen, so CHARACTERS opens instantly */
    fun prefetchCharacters(token: String?) {
        if (token.isNullOrEmpty() || fresh(charCache[token], CHAR_TTL)) return
        scope.launch { try { characters(token) } catch (_: Throwable) { } }
    }

    // ------------------------------------------------------------------ characters

    suspend fun characters(token: String, force: Boolean = false): List<Character> {
        if (!force) charCache[token]?.takeIf { fresh(it, CHAR_TTL) }?.let { return it.value }
        val list = shared("chars|$token") {
            if (useDb) EndlessDirectDb.characters(token) else NovaLocalApi.characters(token)
        }
        charCache[token] = Cached(System.currentTimeMillis(), list)
        return list
    }

    suspend fun createCharacter(token: String, name: String, sex: Int, skin: Int, age: Int = 18, origin: Int = 0) {
        io {
            if (useDb) EndlessDirectDb.createCharacter(token, name, sex, skin, age, origin)
            else NovaLocalApi.createCharacter(token, name, sex, skin, age, origin)
        }
        // the new character is known exactly (level 1, start money, not in the game table yet): no reload needed
        val created = Character(name, sex, skin, 1, EndlessConfig.START_CASH, false, age, origin)
        val old = charCache[token]?.value ?: emptyList()
        charCache[token] = Cached(System.currentTimeMillis(), old.filterNot { it.name.equals(name, true) } + created)
    }

    suspend fun deleteCharacter(token: String, name: String) {
        io { if (useDb) EndlessDirectDb.deleteCharacter(token, name) else NovaLocalApi.deleteCharacter(token, name) }
        charCache[token]?.let { c -> charCache[token] = Cached(c.at, c.value.filterNot { it.name.equals(name, true) }) }
        spawnCache.remove("$token|$name")
    }

    // ------------------------------------------------------------------ reports

    suspend fun createReport(token: String, serverId: Int, reporter: String, violator: String, rule: String,
                             description: String, proof: String): Int =
        io { if (useDb) EndlessDirectDb.createReport(token, serverId, reporter, violator, rule, description, proof)
             else throw ApiException("Reports: please use our Discord ${EndlessConfig.DISCORD_URL}") }

    suspend fun myReports(token: String): List<Report> =
        shared("reports|$token") { if (useDb) EndlessDirectDb.myReports(token) else emptyList() }

    // ------------------------------------------------------------------ PLAY (auto-login window)

    /** when the auto-login window was last opened for which character (in-process; Samp.kt reads it) */
    @Volatile private var ticketAt = 0L
    @Volatile private var ticketName: String? = null
    @Volatile private var ticketSpawn = -1

    /** ms since the launch window was opened for [name] (and [spawn], if given), or Long.MAX_VALUE if never in this process */
    fun ticketAgeMs(name: String, spawn: Int? = null): Long =
        if (ticketName == name && ticketAt > 0 && (spawn == null || spawn == ticketSpawn)) System.currentTimeMillis() - ticketAt
        else Long.MAX_VALUE

    /** Opens a short auto-login window on the game server for this character (see force.pwn Endless_* code). */
    @Suppress("UNUSED_PARAMETER")
    suspend fun play(token: String, name: String, serverId: Int, spawnChoice: Int = 0) {
        shared("play|$token|$name|$spawnChoice") {
            // no waiting for IP services: the API sees the address itself; direct mode uses a background guess
            val ip = if (useDb) PublicIp.cached() else null
            if (useDb) EndlessDirectDb.play(token, name, ip, spawnChoice)
            else Unit   // BREVO: the client sends email + password itself when it joins
        }
        ticketAt = System.currentTimeMillis(); ticketName = name; ticketSpawn = spawnChoice
    }

    // ------------------------------------------------------------------ spawn points

    suspend fun spawnOptions(token: String, name: String): SpawnOptions {
        val key = "$token|$name"
        spawnCache[key]?.takeIf { fresh(it, SPAWN_TTL) }?.let { return it.value }
        val o = shared("spawn|$key") {
            if (useDb) EndlessDirectDb.spawnOptions(token, name) else NovaLocalApi.spawnOptions()
        }
        spawnCache[key] = Cached(System.currentTimeMillis(), o)
        return o
    }

    /** started when a character is picked, so the spawn screen usually has its answer before it is drawn */
    fun prefetchSpawnOptions(token: String?, name: String?) {
        if (token.isNullOrEmpty() || name.isNullOrEmpty() || fresh(spawnCache["$token|$name"], SPAWN_TTL)) return
        scope.launch { try { spawnOptions(token, name) } catch (_: Throwable) { } }
    }

    // ------------------------------------------------------------------ server status

    suspend fun servers(): List<ServerStatus> {
        serverCache?.takeIf { fresh(it, SERVER_TTL) }?.let { return it.value }
        val list = shared("servers") { if (useDb) EndlessDirectDb.servers() else NovaLocalApi.servers() }
        serverCache = Cached(System.currentTimeMillis(), list)
        return list
    }

    // ------------------------------------------------------------------ helpers

    /** Runs blocking work off the main thread; turns every failure into a readable message. */
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        try { block() }
        catch (e: ApiException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) {
            // Throwable, not Exception: never crash the launcher, always show a message
            throw ApiException("Connection error: ${e.message?.take(80) ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Public IPv4 guess for DIRECT-DB debug mode only (the web API records the real address itself).
     * Looked up in the background, all services at the same time, first answer wins, kept 10 minutes.
     * Nothing ever waits for it: the gamemode only writes an IP mismatch to the console.
     */
    object PublicIp {
        private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        @Volatile private var value: String? = null
        @Volatile private var at = 0L
        @Volatile private var running = false

        fun cached(): String? = value?.takeIf { System.currentTimeMillis() - at < 10 * 60_000L }

        fun prefetch() {
            if (!EndlessConfig.USE_DIRECT_DB || running || cached() != null) return
            running = true
            EndlessApi.scope.launch {
                try {
                    val quick = EndlessHttp.client.newBuilder().callTimeout(4, TimeUnit.SECONDS).build()
                    val jobs = listOf("https://api.ipify.org", "https://ipv4.icanhazip.com", "https://v4.ident.me").map { u ->
                        async {
                            try {
                                quick.newCall(Request.Builder().url(u).build()).execute().use { r ->
                                    r.body?.string()?.trim()?.takeIf { r.isSuccessful && IPV4.matches(it) }
                                }
                            } catch (_: Throwable) { null }
                        }
                    }
                    for (j in jobs) { val ip = j.await(); if (ip != null) { value = ip; at = System.currentTimeMillis(); break } }
                    jobs.forEach { it.cancel() }
                } finally { running = false }
            }
        }
    }
}
