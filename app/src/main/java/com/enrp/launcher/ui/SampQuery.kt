package com.enrp.launcher.ui

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress

/**
 * ENDLESS: asks the SA-MP server directly (UDP query "i") for players / max players and measures the ping.
 * Returns null when the server does not answer (offline, or a tunnel that does not forward UDP).
 * Blocking – call it on Dispatchers.IO.
 */
object SampQuery {
    data class Info(val players: Int, val maxPlayers: Int, val pingMs: Int, val hostname: String)

    fun query(host: String, port: Int, timeoutMs: Int = 2000): Info? {
        if (host.isBlank() || port <= 0) return null
        return try {
            val addr = InetAddress.getAllByName(host).firstOrNull { it is Inet4Address } ?: return null
            val ip = addr.address
            val req = ByteArray(11)
            "SAMP".toByteArray().copyInto(req, 0)
            ip.copyInto(req, 4)
            req[8] = (port and 0xFF).toByte(); req[9] = ((port shr 8) and 0xFF).toByte()
            req[10] = 'i'.code.toByte()
            DatagramSocket().use { sock ->
                sock.soTimeout = timeoutMs
                val start = System.nanoTime()
                sock.send(DatagramPacket(req, req.size, addr, port))
                val buf = ByteArray(2048)
                val pkt = DatagramPacket(buf, buf.size)
                sock.receive(pkt)
                val ping = ((System.nanoTime() - start) / 1_000_000L).toInt()
                if (pkt.length < 11 + 5) return null
                var o = 11
                o += 1 // password flag
                val players = (buf[o].toInt() and 0xFF) or ((buf[o + 1].toInt() and 0xFF) shl 8); o += 2
                val max = (buf[o].toInt() and 0xFF) or ((buf[o + 1].toInt() and 0xFF) shl 8); o += 2
                var name = ""
                if (pkt.length >= o + 4) {
                    val len = (buf[o].toInt() and 0xFF) or ((buf[o + 1].toInt() and 0xFF) shl 8) or
                        ((buf[o + 2].toInt() and 0xFF) shl 16) or ((buf[o + 3].toInt() and 0xFF) shl 24)
                    o += 4
                    if (len in 1..256 && pkt.length >= o + len) name = String(buf, o, len, Charsets.ISO_8859_1)
                }
                Info(players, max, ping, name)
            }
        } catch (e: Exception) { null }
    }
}
