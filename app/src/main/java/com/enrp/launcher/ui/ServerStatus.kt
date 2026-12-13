package com.enrp.launcher.ui

import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.EndlessConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ENDLESS: online / max / ping of every configured server.
 * ENDLESS (performance): the result is cached for 15 s and a running check is shared, so Home (onCreate + onResume)
 * and "Choose your city" no longer start the same UDP query + API call two or three times. [cached] gives the last
 * result at once, so the card can show it before the fresh check finishes.
 */
object ServerStatus {
    data class Status(val online: Int, val max: Int, val pingMs: Int, val up: Boolean)

    private const val TTL = 15_000L
    @Volatile private var last: Map<Int, Status>? = null
    @Volatile private var lastAt = 0L
    @Volatile private var running: CompletableDeferred<Map<Int, Status>>? = null

    /** last known status (null = never checked in this process) */
    fun cached(): Map<Int, Status>? = last

    suspend fun load(): Map<Int, Status> {
        last?.takeIf { System.currentTimeMillis() - lastAt < TTL }?.let { return it }
        val existing = synchronized(this) {
            running ?: CompletableDeferred<Map<Int, Status>>().also { d ->
                running = d
                EndlessApi.scope.launch {
                    try { d.complete(fetch()) } catch (e: Throwable) { d.completeExceptionally(e) }
                    finally { synchronized(this@ServerStatus) { if (running === d) running = null } }
                }
            }
        }
        return existing.await()
    }

    private suspend fun fetch(): Map<Int, Status> = coroutineScope {
        // 1) the database (written every 30 s by force.pwn Endless_ReportOnline) – works behind any tunnel
        val dbAsync = async { try { EndlessApi.servers() } catch (e: Exception) { emptyList() } }
        // 2) the SA-MP query (real ping) – only when the server answers UDP
        val udp = EndlessConfig.SERVERS.filter { !it.comingSoon }.map { s ->
            async(Dispatchers.IO) { s.id to SampQuery.query(s.ip, s.port, 1500) }
        }.awaitAll().toMap()
        val db = dbAsync.await().associateBy { it.id }
        val map = EndlessConfig.SERVERS.associate { s ->
            val q = udp[s.id]
            val d = db[s.id]
            s.id to when {
                q != null -> Status(q.players, q.maxPlayers, q.pingMs, true)
                d != null -> Status(d.online, if (d.max > 0) d.max else 1000, -1, d.up)
                else -> Status(0, 1000, -1, false)
            }
        }
        last = map; lastAt = System.currentTimeMillis()
        map
    }

    fun pingColor(ms: Int): Int = when { ms < 0 -> Ui.MUTED; ms <= 80 -> Ui.GREEN; ms <= 150 -> Ui.YELLOW; else -> Ui.RED }
    fun pingLevel(ms: Int): Int = when { ms < 0 -> 2; ms <= 60 -> 4; ms <= 110 -> 3; ms <= 180 -> 2; else -> 1 }

    suspend fun loadSafe(): Map<Int, Status> = withContext(Dispatchers.Main) { try { load() } catch (e: Exception) { emptyMap() } }
}
