package com.enrp.launcher.endless

import com.enrp.launcher.endless.EndlessCacheDownloader.CacheException
import com.enrp.launcher.endless.EndlessCacheDownloader.IndexEntry
import com.enrp.launcher.endless.EndlessCacheDownloader.Progress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.coroutines.coroutineContext

/**
 * ENDLESS: per-file updates straight from cache.zip – no manifest, no extra tools.
 *
 * You only upload a new cache.zip (same CACHE_ZIP_URL, or a new link in EndlessConfig). On PLAY the launcher:
 *  1. asks the host for the zip's size (+ ETag / Last-Modified). Same as last time -> nothing changed, start at once.
 *  2. otherwise reads ONLY the zip's file list from the end of the zip (HTTP Range request, usually < 1 MB).
 *     Every file there has its size and CRC-32 checksum.
 *  3. compares them with the files installed on the phone (the list saved after the last install).
 *  4. shows "UPDATE AVAILABLE – Download size: 10.00 MB" for exactly the files that are new or different,
 *     and downloads only their bytes out of cache.zip (again with Range requests).
 *
 * Needs a host that supports HTTP Range requests (almost all do: Supabase storage, R2, S3, GitHub releases, nginx...).
 * If it does not, the launcher falls back to downloading the whole zip when the zip changed.
 */
object EndlessCacheUpdater {

    private const val TAG = "EndlessUpdate"
    private const val WORK_DIR = ".endless_dl/update"
    private const val SPACE_RESERVE = 50L * 1024 * 1024
    private const val MERGE_GAP = 256L * 1024            // neighbouring changed files are fetched in one request
    private const val MAX_GROUP = 32L * 1024 * 1024

    /** One file inside the remote cache.zip. */
    class RemoteEntry(
        val path: String, val method: Int, val flags: Int, val crc: Long,
        val compSize: Long, val size: Long, val offset: Long
    ) { var end: Long = 0 }   // where the next zip record starts (end of this file's bytes)

    /** One byte range of cache.zip that holds one or more changed files. */
    class Group(val start: Long, val end: Long, val entries: List<RemoteEntry>) {
        val bytes: Long get() = end - start
        val partName: String get() = "g_${start}_$end.part"
    }

    class Plan(
        val url: String,
        val zipSize: Long,
        val stamp: String,
        val all: List<IndexEntry>,          // the complete new file list (saved after the update)
        val groups: List<Group>,
        val changedPaths: List<String>,
        /** true = nothing changed on the server, only files that went missing on the phone are restored */
        val repairOnly: Boolean
    ) {
        val downloadBytes: Long get() = groups.sumOf { it.bytes }
        val fileCount: Int get() = changedPaths.size
    }

    sealed class Result {
        /** Phone has exactly the server's files. */
        data class UpToDate(val stamp: String) : Result()
        /** Some files are new / changed / missing: download only these. */
        class Changes(val plan: Plan) : Result()
        /** Something changed but it can't be fetched per file (host without Range support, ...): whole zip. */
        data class NeedFull(val zipSize: Long, val reason: String) : Result()
        /** Host not reachable. */
        object Offline : Result()
    }

    // =====================================================================================
    // 1. check
    // =====================================================================================

    /**
     * @param savedStamp  the host's answer (size|etag|last-modified) saved after the last install/update
     * @param mustRepair  paths that are missing / wrong on the phone (LoadGameActivity.missingGameFiles)
     * @param outdated    EndlessConfig.CACHE_VERSION was raised
     */
    suspend fun check(gameDir: File, savedStamp: String?, mustRepair: List<String>, outdated: Boolean): Result =
        withContext(Dispatchers.IO) {
        for (url in EndlessCacheDownloader.candidateUrls()) {
            val probe = try { probe(url) } catch (e: Exception) {
                android.util.Log.w(TAG, "probe $url failed: ${e.message}"); null
            } ?: continue
            val (total, rangeOk, stamp, hasValidator) = probe
            val sameAsBefore = savedStamp != null && stamp == savedStamp

            // nothing changed on the host and nothing missing on the phone: no need to read the file list
            if (mustRepair.isEmpty() && !outdated && sameAsBefore && hasValidator) return@withContext Result.UpToDate(stamp)

            if (!rangeOk) {
                android.util.Log.w(TAG, "host does not support Range requests – per-file updates not possible")
                return@withContext if (mustRepair.isNotEmpty() || outdated || (savedStamp != null && !sameAsBefore))
                    Result.NeedFull(total, "host without Range support")
                else Result.UpToDate(stamp)   // first check after a full install: remember the stamp
            }
            return@withContext try {
                plan(gameDir, url, total, stamp, mustRepair)
            } catch (e: CacheException) {
                android.util.Log.w(TAG, "per-file check not possible: ${e.message}")
                Result.NeedFull(total, e.message ?: "")
            } catch (e: IOException) {
                android.util.Log.w(TAG, "reading the file list failed: ${e.message}")
                Result.Offline
            }
        }
        Result.Offline
    }

    private data class Probe(val total: Long, val rangeOk: Boolean, val stamp: String, val hasValidator: Boolean)

    private fun probe(url: String): Probe? {
        val c = open(url, "bytes=0-0")
        try {
            val type = c.contentType ?: ""
            if (type.startsWith("text/html") || type.startsWith("application/json")) return null
            val etag = c.getHeaderField("ETag")?.trim().orEmpty()
            val mod = c.getHeaderField("Last-Modified")?.trim().orEmpty()
            return when (c.responseCode) {
                206 -> {
                    val total = c.getHeaderField("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: return null
                    Probe(total, true, "$total|$etag|$mod", etag.isNotEmpty() || mod.isNotEmpty())
                }
                200 -> {
                    val total = c.contentLengthLong
                    if (total <= 0) null else Probe(total, false, "$total|$etag|$mod", etag.isNotEmpty() || mod.isNotEmpty())
                }
                else -> null
            }
        } finally { c.disconnect() }
    }

    private fun plan(gameDir: File, url: String, total: Long, stamp: String, mustRepair: List<String>): Result {
        val remote = readCentralDirectory(url, total)
        val root = gameDir.canonicalFile
        val prefix = EndlessCacheDownloader.commonPrefix(remote.map { it.path })

        // same mapping as EndlessCacheDownloader.unpack: strip the top folder, skip folders, last duplicate wins
        val byKey = LinkedHashMap<String, RemoteEntry>()
        for (e in remote) {
            val name = e.path.replace('\\', '/').removePrefix(prefix).trimStart('/')
            if (name.isEmpty() || name.endsWith("/")) continue
            val out = File(root, name).canonicalFile
            if (!out.path.startsWith(root.path + File.separator)) continue
            val key = name.lowercase()
            byKey.remove(key)
            byKey[key] = RemoteEntry(name, e.method, e.flags, e.crc, e.compSize, e.size, e.offset).also { it.end = e.end }
        }
        if (byKey.isEmpty()) throw CacheException("cache.zip on the host is empty")

        val local = EndlessCacheDownloader.readIndex(gameDir)
        val changed = LinkedHashMap<String, RemoteEntry>()
        var serverChanged = false
        for ((key, e) in byKey) {
            val have = local[key]
            if (have == null || have.size != e.size || have.crc != e.crc) { changed[key] = e; serverChanged = true }
            else if (!File(root, have.path).isFile) changed[key] = e               // deleted on the phone
        }
        // files the phone reported as missing / wrong size: a path, or a folder ("data")
        for (m in mustRepair) {
            val k = m.replace('\\', '/').trim('/').lowercase()
            if (k.isEmpty() || k.startsWith("(")) continue
            val hit = byKey[k]
            if (hit != null) { changed[k] = hit; continue }
            val inside = byKey.filterKeys { it.startsWith("$k/") }
            if (inside.isEmpty()) throw CacheException("$m is not in cache.zip")
            changed.putAll(inside)
        }

        // complete new file list, keeping the letter case of files already on the phone
        val all = byKey.map { (key, e) -> IndexEntry(local[key]?.path ?: e.path, e.size, e.crc) }

        if (changed.isEmpty()) {
            if (local.keys != byKey.keys) {                       // only files were removed from cache.zip
                removeDeleted(root, local, byKey.keys)
                EndlessCacheDownloader.writeIndex(gameDir, all)
            }
            return Result.UpToDate(stamp)
        }
        for (e in changed.values) {
            if (e.flags and 1 != 0) throw CacheException("${e.path} is encrypted in cache.zip")
            if (e.method != 0 && e.method != 8) throw CacheException("${e.path} uses an unsupported compression (${e.method})")
        }

        // group neighbouring files into one request
        val sorted = changed.values.sortedBy { it.offset }
        val groups = ArrayList<Group>()
        var cur = ArrayList<RemoteEntry>()
        var gStart = 0L; var gEnd = 0L
        for (e in sorted) {
            if (cur.isNotEmpty() && (e.offset - gEnd > MERGE_GAP || e.end - gStart > MAX_GROUP)) {
                groups.add(Group(gStart, gEnd, cur)); cur = ArrayList()
            }
            if (cur.isEmpty()) gStart = e.offset
            cur.add(e); gEnd = e.end
        }
        if (cur.isNotEmpty()) groups.add(Group(gStart, gEnd, cur))

        val paths = changed.keys.map { k -> local[k]?.path ?: changed.getValue(k).path }
        android.util.Log.i(TAG, "${paths.size} file(s) to update, ${EndlessCacheDownloader.fmt(groups.sumOf { it.bytes })}: " + paths.take(20))
        return Result.Changes(Plan(url, total, stamp, all, groups, paths, repairOnly = !serverChanged))
    }

    // =====================================================================================
    // zip file list (central directory), read with Range requests
    // =====================================================================================

    private fun readCentralDirectory(url: String, total: Long): List<RemoteEntry> {
        if (total < 22) throw CacheException("cache.zip on the host is too small")
        val tailLen = minOf(total, 128L * 1024)
        val tailStart = total - tailLen
        val tail = fetch(url, tailStart, total - 1, total)

        // end of central directory record (searched from the back; a zip comment may follow it)
        var eocd = -1
        var i = tail.size - 22
        while (i >= 0) {
            if (u32(tail, i) == 0x06054b50L && i + 22 + u16(tail, i + 20) <= tail.size) { eocd = i; break }
            i--
        }
        if (eocd < 0) throw CacheException("cache.zip on the host is not a zip file")
        var count = u16(tail, eocd + 10).toLong()
        var cdSize = u32(tail, eocd + 12)
        var cdOffset = u32(tail, eocd + 16)

        // ZIP64 (big zips / many files)
        if (count == 0xFFFFL || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) {
            val loc = eocd - 20
            if (loc < 0 || u32(tail, loc) != 0x07064b50L) throw CacheException("ZIP64 record not found")
            val z64 = u64(tail, loc + 8)
            val rec = if (z64 >= tailStart && z64 + 56 <= total) tail.copyOfRange((z64 - tailStart).toInt(), (z64 - tailStart + 56).toInt())
                      else fetch(url, z64, z64 + 55, total)
            if (u32(rec, 0) != 0x06064b50L) throw CacheException("ZIP64 record damaged")
            count = u64(rec, 32); cdSize = u64(rec, 40); cdOffset = u64(rec, 48)
        }
        if (cdOffset + cdSize > total || cdSize > 128L * 1024 * 1024) throw CacheException("file list of cache.zip is damaged")

        val cd = if (cdOffset >= tailStart) tail.copyOfRange((cdOffset - tailStart).toInt(), (cdOffset - tailStart + cdSize).toInt())
                 else fetch(url, cdOffset, cdOffset + cdSize - 1, total)

        val out = ArrayList<RemoteEntry>(count.toInt().coerceIn(16, 100_000))
        var p = 0
        while (p + 46 <= cd.size && u32(cd, p) == 0x02014b50L) {
            val flags = u16(cd, p + 8)
            val method = u16(cd, p + 10)
            val crc = u32(cd, p + 16)
            var comp = u32(cd, p + 20)
            var size = u32(cd, p + 24)
            val nLen = u16(cd, p + 28); val xLen = u16(cd, p + 30); val cLen = u16(cd, p + 32)
            var offset = u32(cd, p + 42)
            if (p + 46 + nLen + xLen > cd.size) break
            val name = String(cd, p + 46, nLen, Charsets.UTF_8)
            // ZIP64 extra field: only the values that are 0xFFFFFFFF are stored there, in this order
            var x = p + 46 + nLen
            val xEnd = x + xLen
            while (x + 4 <= xEnd) {
                val id = u16(cd, x); val len = u16(cd, x + 2)
                if (id == 0x0001) {
                    var q = x + 4
                    if (size == 0xFFFFFFFFL && q + 8 <= x + 4 + len) { size = u64(cd, q); q += 8 }
                    if (comp == 0xFFFFFFFFL && q + 8 <= x + 4 + len) { comp = u64(cd, q); q += 8 }
                    if (offset == 0xFFFFFFFFL && q + 8 <= x + 4 + len) { offset = u64(cd, q) }
                }
                x += 4 + len
            }
            out.add(RemoteEntry(name, method, flags, crc, comp, size, offset))
            p += 46 + nLen + xLen + cLen
        }
        if (out.isEmpty()) throw CacheException("file list of cache.zip is empty")

        // each file's bytes end where the next record (or the file list) starts
        val starts = (out.map { it.offset } + cdOffset).distinct().sorted()
        for (e in out) {
            val idx = starts.binarySearch(e.offset)
            e.end = if (idx >= 0 && idx + 1 < starts.size) starts[idx + 1] else cdOffset
            if (e.offset >= cdOffset || e.end <= e.offset || e.end - e.offset < 30 + e.compSize)
                if (!e.path.endsWith("/")) throw CacheException("cache.zip has an unusual layout (${e.path})")
        }
        return out
    }

    /** Downloads bytes [from..to] (inclusive). */
    private fun fetch(url: String, from: Long, to: Long, expectTotal: Long): ByteArray {
        val len = (to - from + 1).toInt()
        var last: IOException? = null
        repeat(3) { attempt ->
            try {
                val c = open(url, "bytes=$from-$to")
                try {
                    checkRange(c, from, expectTotal)
                    val buf = ByteArray(len)
                    c.inputStream.use { input ->
                        var n = 0
                        while (n < len) { val r = input.read(buf, n, len - n); if (r < 0) break; n += r }
                        if (n < len) throw IOException("connection closed early")
                    }
                    return buf
                } finally { c.disconnect() }
            } catch (e: CacheException) { throw e
            } catch (e: IOException) { last = e; Thread.sleep(1000L * (attempt + 1)) }
        }
        throw last ?: IOException("download failed")
    }

    private fun checkRange(c: HttpURLConnection, from: Long, expectTotal: Long) {
        if (c.responseCode != 206) throw IOException("HTTP ${c.responseCode} (range)")
        val cr = c.getHeaderField("Content-Range") ?: throw IOException("no Content-Range")
        val start = cr.substringAfter("bytes", "").trim().substringBefore('-').trim().toLongOrNull()
        val tot = cr.substringAfterLast('/').trim().toLongOrNull()
        if (start != from) throw IOException("host sent the wrong part of the file")
        if (tot != null && tot != expectTotal)
            throw CacheException("The game files on the server were changed during the update.\nPress PLAY again.")
    }

    private fun open(url: String, range: String): HttpURLConnection {
        var current = url
        repeat(8) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) EndlessLauncher")
            c.setRequestProperty("Accept", "*/*")
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("Cache-Control", "no-cache")
            c.setRequestProperty("Range", range)
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException("bad redirect")
                current = URL(URL(current), loc).toString()
                c.disconnect()
                return@repeat
            }
            return c
        }
        throw IOException("too many redirects")
    }

    // =====================================================================================
    // 2. download + install the changed files
    // =====================================================================================

    suspend fun apply(gameDir: File, plan: Plan, onProgress: (Progress) -> Unit) = withContext(Dispatchers.IO) {
        val work = File(gameDir, WORK_DIR).apply { mkdirs() }
        // parts of an older plan (zip changed again since) are useless
        val keep = plan.groups.map { it.partName }.toSet()
        work.listFiles()?.forEach { if (it.name !in keep) it.delete() }

        val local = EndlessCacheDownloader.readIndex(gameDir)
        val root = gameDir.canonicalFile
        fun target(e: RemoteEntry): File = File(root, local[e.path.lowercase()]?.path ?: e.path)

        // space: biggest download part + growth of all files + one temp copy of the biggest file
        val growth = plan.groups.sumOf { g -> g.entries.sumOf { e -> maxOf(0L, e.size - target(e).let { if (it.isFile) it.length() else 0L }) } }
        val need = (plan.groups.maxOfOrNull { it.bytes } ?: 0L) + growth +
            (plan.groups.flatMap { it.entries }.maxOfOrNull { it.size } ?: 0L) + SPACE_RESERVE
        val free = root.usableSpace
        if (need > free) throw CacheException("Not enough free space for the update.\nNeeded: ${EndlessCacheDownloader.fmt(need)}, free: ${EndlessCacheDownloader.fmt(free)}.")

        val total = plan.downloadBytes.coerceAtLeast(1L)
        var doneBefore = 0L
        var lastTime = System.currentTimeMillis(); var lastBytes = 0L; var speed = 0L
        val report: (Long) -> Unit = { now ->
            val t = System.currentTimeMillis()
            if (t - lastTime >= 500) {
                speed = (now - lastBytes) * 1000 / (t - lastTime); lastTime = t; lastBytes = now
            }
        }
        withContext(Dispatchers.Main) { onProgress(Progress(0, total, 0)) }

        for (g in plan.groups) {
            val part = File(work, g.partName)
            var attempt = 0
            while (part.length() < g.bytes) {
                coroutineContext.ensureActive()
                try {
                    downloadPart(plan, g, part) { have ->
                        val now = doneBefore + have
                        val t = System.currentTimeMillis()
                        if (t - lastTime >= 500) { report(now); onProgressMain(onProgress, Progress(now, total, speed)) }
                    }
                } catch (e: CacheException) { throw e
                } catch (e: IOException) {
                    coroutineContext.ensureActive()
                    android.util.Log.w(TAG, "part ${g.partName} attempt ${attempt + 1}: ${e.message}")
                    if (++attempt >= 8) throw CacheException("Could not download the update right now (${e.message}).\n" +
                        "Check your internet connection and try again – it continues where it stopped.")
                    delay(minOf(2000L * attempt, 15_000L))
                }
            }
            if (part.length() != g.bytes) { part.delete(); throw CacheException("The update download is damaged. Press PLAY again.") }

            // unpack the files of this part, each checked with its CRC-32
            for (e in g.entries) {
                coroutineContext.ensureActive()
                extract(part, g, e, target(e))
                local[e.path.lowercase()] = IndexEntry(target(e).relativeTo(root).path.replace(File.separatorChar, '/'), e.size, e.crc)
            }
            EndlessCacheDownloader.writeIndex(gameDir, local.values)   // an interrupted update continues from here
            part.delete()
            doneBefore += g.bytes
            report(doneBefore)
            withContext(Dispatchers.Main) { onProgress(Progress(doneBefore, total, speed)) }
        }

        // files that are no longer in cache.zip are removed, then the complete new file list is saved
        removeDeleted(root, local, plan.all.map { it.path.lowercase() }.toSet())
        EndlessCacheDownloader.writeIndex(gameDir, plan.all)
        // damaged-archive note for the changed .img files
        updateDamagedNote(root, plan.groups.flatMap { g -> g.entries.map { target(it) } })
        File(root, "CINFO.BIN").delete()
        File(root, "models/MINFO.BIN").delete()
        work.deleteRecursively()
        work.parentFile?.let { if (it.list()?.isEmpty() == true) it.delete() }
    }

    private suspend fun onProgressMain(cb: (Progress) -> Unit, p: Progress) = withContext(Dispatchers.Main) { cb(p) }

    private suspend fun downloadPart(plan: Plan, g: Group, part: File, onBytes: suspend (Long) -> Unit) {
        val have = part.length()
        val from = g.start + have
        val c = open(plan.url, "bytes=$from-${g.end - 1}")
        try {
            checkRange(c, from, plan.zipSize)
            val type = c.contentType ?: ""
            if (type.startsWith("text/html")) throw IOException("the server answered with a web page")
            val buf = ByteArray(256 * 1024)
            var got = have
            c.inputStream.use { input ->
                FileOutputStream(part, true).use { out ->
                    while (got < g.bytes) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf, 0, minOf(buf.size.toLong(), g.bytes - got).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        onBytes(got)
                    }
                }
            }
            if (got < g.bytes) throw IOException("connection closed early")
        } finally { c.disconnect() }
    }

    private fun extract(part: File, g: Group, e: RemoteEntry, out: File) {
        val pos = e.offset - g.start
        val head = ByteArray(30)
        java.io.RandomAccessFile(part, "r").use { raf -> raf.seek(pos); raf.readFully(head) }
        if (u32(head, 0) != 0x04034b50L) throw CacheException("The update download is damaged (${e.path}). Press PLAY again.")
        val dataPos = pos + 30 + u16(head, 26) + u16(head, 28)
        if (dataPos + e.compSize > part.length()) throw CacheException("The update download is damaged (${e.path}). Press PLAY again.")

        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, out.name + ".endless_new")
        val crc = CRC32()
        var len = 0L
        FileInputStream(part).use { fin ->
            fin.channel.position(dataPos)
            val raw: InputStream = Bounded(fin, e.compSize)
            val input = if (e.method == 8) InflaterInputStream(raw, Inflater(true), 64 * 1024) else raw
            input.use {
                FileOutputStream(tmp).use { o ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n); crc.update(buf, 0, n); len += n
                    }
                }
            }
        }
        if (len != e.size || crc.value != e.crc) {
            tmp.delete(); part.delete()
            android.util.Log.e(TAG, "update entry damaged: ${e.path} (size $len/${e.size}, crc ${crc.value}/${e.crc})")
            throw CacheException("The update download is damaged (${e.path}). Press PLAY again.")
        }
        if (!tmp.renameTo(out)) {
            out.delete()
            if (!tmp.renameTo(out)) { tmp.delete(); throw CacheException("Could not save ${e.path}.\nFree some space and press PLAY again.") }
        }
    }

    /** Deletes cache files that were installed before but are not in the new cache.zip (never the game's own settings). */
    private fun removeDeleted(root: File, installed: Map<String, IndexEntry>, keep: Set<String>) {
        for ((key, e) in installed) {
            if (key in keep) continue
            if (e.path.substringAfterLast('/').lowercase() in EndlessCacheDownloader.MUTABLE_NAMES) continue
            val f = File(root, e.path).canonicalFile
            if (!f.path.startsWith(root.path + File.separator)) continue
            if (f.isFile && f.delete()) android.util.Log.i(TAG, "removed (not in cache.zip any more): ${e.path}")
        }
    }

    private fun updateDamagedNote(root: File, changed: List<File>) {
        val note = File(root, EndlessCacheDownloader.DAMAGED_NAME)
        val changedRel = changed.map { it.relativeTo(root).path.replace(File.separatorChar, '/') }
        val lines = (if (note.isFile) note.readLines() else emptyList()).filter { line ->
            line.isNotBlank() && changedRel.none { line.startsWith("$it ", ignoreCase = true) }
        }.toMutableList()
        for ((i, f) in changed.withIndex()) {
            if (!f.name.endsWith(".img", ignoreCase = true)) continue
            EndlessCacheDownloader.imgProblem(f)?.let { lines.add("${changedRel[i]} ($it)") }
        }
        try { if (lines.isEmpty()) note.delete() else note.writeText(lines.joinToString("\n")) } catch (e: Exception) { }
    }

    /** reads at most [left] bytes */
    private class Bounded(private val inp: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = if (left <= 0) -1 else inp.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = inp.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
        override fun close() {}   // the FileInputStream is closed by its own use {}
    }

    // little-endian readers
    private fun u16(b: ByteArray, p: Int): Int = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, p: Int): Long = (u16(b, p).toLong()) or (u16(b, p + 2).toLong() shl 16)
    private fun u64(b: ByteArray, p: Int): Long = u32(b, p) or (u32(b, p + 4) shl 32)
}
