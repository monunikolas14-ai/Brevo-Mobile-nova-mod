package com.enrp.launcher.endless

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext

/**
 * Downloads the whole game cache as one zip (resumable: an interrupted download continues where it stopped)
 * and unpacks it into the game folder.
 */
object EndlessCacheDownloader {

    data class Progress(val done: Long, val total: Long, val bytesPerSec: Long) {
        val percent: Int get() = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
    }

    class CacheException(message: String) : Exception(message)

    private const val PART_NAME = "endless_cache.zip.part"
    private const val ZIP_NAME = "endless_cache.zip"

    private fun workDir(gameDir: File) = File(gameDir, ".endless_dl").apply { mkdirs() }

    /**
     * ENDLESS FIX "game files are temporarily unavailable" (happened only sometimes):
     * the cache is on Dropbox. Dropbox now and then answers with a web page instead of the file (traffic limit,
     * "too many requests" 429, temporary 404 / 5xx, the expiring `st=` token in the shared link). Before, the
     * FIRST such answer stopped the download with that message.
     * Now: every one of these answers is retried with a pause, alternative download addresses of the same file are
     * tried (dl.dropboxusercontent.com, link without `st=`, EndlessConfig.CACHE_ZIP_MIRRORS), the first bytes are
     * checked to really be a zip, and a half-downloaded file from an older CACHE_VERSION is thrown away.
     */
    private class RetryableException(message: String) : IOException(message)

    @Volatile private var goodUrl: String? = null   // the address that worked last time (this app start)

    /** All addresses to try, best first. */
    fun candidateUrls(): List<String> {
        val out = LinkedHashSet<String>()
        goodUrl?.let { out.add(it) }
        val base = listOf(EndlessConfig.CACHE_ZIP_URL) + EndlessConfig.CACHE_ZIP_MIRRORS
        for (u in base) {
            val url = u.trim()
            if (url.isEmpty() || url.contains("YOUR")) continue
            if (url.contains("dropbox.com")) {
                val clean = dropboxClean(url)
                out.add(clean.replace("://www.dropbox.com/", "://dl.dropboxusercontent.com/")
                    .replace("://dropbox.com/", "://dl.dropboxusercontent.com/"))
                out.add(clean)
                out.add(url)
            } else out.add(url)
        }
        return out.toList()
    }

    /** Dropbox link without the expiring "st=" token and with dl=1 (direct download). */
    private fun dropboxClean(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return "$url?dl=1"
        val params = url.substring(q + 1).split('&').filter { it.isNotEmpty() && !it.startsWith("st=") && !it.startsWith("dl=") && !it.startsWith("raw=") }
        return url.substring(0, q) + "?" + (params + "dl=1").joinToString("&")
    }

    /** Size of the zip on the server (-1 if no address answers with the file). */
    suspend fun remoteSize(): Long = withContext(Dispatchers.IO) {
        for (u in candidateUrls()) {
            try {
                val c = open(u, 0)
                val ok = c.responseCode in 200..299 && !(c.contentType ?: "").startsWith("text/html")
                val len = c.contentLengthLong
                c.disconnect()
                if (ok && len > 0) return@withContext len
            } catch (e: Exception) { }
        }
        -1L
    }

    private const val VER_NAME = "endless_cache.ver"

    /** Returns the finished zip file. */
    suspend fun download(gameDir: File, onProgress: (Progress) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = workDir(gameDir)
        val zip = File(dir, ZIP_NAME)
        val part = File(dir, PART_NAME)
        val ver = File(dir, VER_NAME)

        // a zip / half download that belongs to an OLDER cache version must not be used
        val savedVer = try { ver.readText().trim().toInt() } catch (e: Exception) { -1 }
        if (savedVer != EndlessConfig.CACHE_VERSION) {
            zip.delete(); part.delete()
            try { ver.writeText(EndlessConfig.CACHE_VERSION.toString()) } catch (e: Exception) { }
        }
        if (zip.exists() && zip.length() > 0 && looksLikeZip(zip)) return@withContext zip
        zip.delete()

        val urls = candidateUrls()
        if (urls.isEmpty()) throw CacheException("The download address of the game files is not set (EndlessConfig.CACHE_ZIP_URL).")
        var attempt = 0
        var urlIndex = 0
        var lastError = ""
        val maxAttempts = maxOf(8, urls.size * 3)
        while (true) {
            val url = urls[urlIndex % urls.size]
            try {
                downloadOnce(url, part, onProgress)
                if (!looksLikeZip(part)) { part.delete(); throw RetryableException("the downloaded file is not a zip") }
                if (!part.renameTo(zip)) throw CacheException("Could not save the downloaded file.")
                goodUrl = url
                return@withContext zip
            } catch (e: CacheException) {
                throw e                                   // not enough space etc. – retrying does not help
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                lastError = e.message ?: e.javaClass.simpleName
                android.util.Log.w("EndlessCache", "download attempt ${attempt + 1} via $url failed: $lastError")
                if (++attempt >= maxAttempts) break
                // a web page / 404 / 429 / 5xx from this address: try the next address
                if (e is RetryableException) urlIndex++
                delay(minOf(2000L * attempt, 15_000L))   // network hiccup / rate limit: wait, then resume
            }
        }
        throw CacheException("Could not download the game files right now ($lastError).\n" +
            "Check your internet connection and press PLAY again – the download continues where it stopped.")
    }

    /** a zip file starts with "PK" */
    private fun looksLikeZip(f: File): Boolean = try {
        f.inputStream().use { val b = ByteArray(2); it.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() }
    } catch (e: Exception) { false }

    private fun open(url: String, from: Long): HttpURLConnection {
        var current = url
        repeat(8) { // follow redirects (also http <-> https)
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) EndlessLauncher")
            c.setRequestProperty("Accept", "*/*")
            c.setRequestProperty("Accept-Encoding", "identity")
            if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw RetryableException("bad redirect")
                current = URL(URL(current), loc).toString()
                c.disconnect()
                return@repeat
            }
            return c
        }
        throw RetryableException("too many redirects")
    }

    private suspend fun downloadOnce(url: String, part: File, onProgress: (Progress) -> Unit) {
        var have = if (part.exists()) part.length() else 0L
        val c = open(url, have)
        val code = c.responseCode
        val total: Long
        when (code) {
            206 -> total = have + c.contentLengthLong
            200 -> { have = 0; part.delete(); total = c.contentLengthLong }   // server can't resume: start over
            416 -> {                                                           // range not satisfiable
                c.disconnect()
                if (have > 0 && looksLikeZip(part)) return                     // already complete
                part.delete(); throw RetryableException("HTTP 416")
            }
            else -> { c.disconnect(); throw RetryableException("HTTP $code") } // 404 / 429 / 5xx: temporary on Dropbox
        }
        val type = c.contentType ?: ""
        if (type.startsWith("text/html") || type.startsWith("application/json")) {
            c.disconnect()
            throw RetryableException("the server answered with a web page instead of the file")
        }

        // free space: the zip + roughly the same again for unpacking
        val free = part.parentFile?.usableSpace ?: Long.MAX_VALUE
        if (total > 0 && (total - have) + total > free) {
            c.disconnect()
            throw CacheException("Not enough free space.\nNeeded: ${fmt((total - have) + total)}, free: ${fmt(free)}.")
        }

        val buf = ByteArray(256 * 1024)
        var done = have
        var lastTime = System.currentTimeMillis()
        var lastBytes = done
        var speed = 0L
        c.inputStream.use { input ->
            FileOutputStream(part, have > 0).use { out ->
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    // a fresh download must start with "PK" (zip); anything else is an error page from the host
                    if (done == 0L && n >= 2 && !(buf[0] == 'P'.code.toByte() && buf[1] == 'K'.code.toByte()))
                        throw RetryableException("the server sent something that is not the game files")
                    out.write(buf, 0, n)
                    done += n
                    val now = System.currentTimeMillis()
                    if (now - lastTime >= 500) {
                        speed = (done - lastBytes) * 1000 / (now - lastTime)
                        lastTime = now; lastBytes = done
                        val p = Progress(done, total, speed)
                        withContext(Dispatchers.Main) { onProgress(p) }
                    }
                }
            }
        }
        c.disconnect()
        if (total > 0 && done < total) throw IOException("connection closed early")
        withContext(Dispatchers.Main) { onProgress(Progress(done, if (total > 0) total else done, speed)) }
    }

    // =====================================================================================
    // ENRP: unpack + careful check of every file
    // =====================================================================================

    /** One file of the cache as it is in the zip (path relative to the game folder). */
    data class IndexEntry(val path: String, val size: Long, val crc: Long)

    /**
     * Result of [verify].
     *  badFiles        – missing, wrong size or wrong content on the phone (storage write problem → extract again)
     *  damagedArchives – .img archives whose own structure is broken. They are like that INSIDE cache.zip,
     *                    so downloading again does not help: the cache on the server must be fixed.
     */
    class Report(val badFiles: List<String>, val damagedArchives: List<String>)

    internal const val INDEX_NAME = ".endless_cache_index.txt"
    internal const val DAMAGED_NAME = ".endless_cache_damaged.txt"
    private const val SPACE_RESERVE = 50L * 1024 * 1024

    /**
     * Unpacks the zip into gameDir. Every file is checked while it is written: its size and CRC-32 must match
     * the zip, otherwise the download is broken (the zip is deleted so PLAY downloads it again).
     * [only] = extract just these paths (repair pass). The zip is NOT deleted here – call [finish] when all checks passed.
     * Returns every file of the cache.
     */
    suspend fun unpack(zipFile: File, gameDir: File, only: Set<String>? = null, onProgress: (Int) -> Unit): List<IndexEntry> =
        withContext(Dispatchers.IO) {
        val root = gameDir.canonicalFile
        if (only == null) File(root, DAMAGED_NAME).delete()   // a new cache: forget the old "damaged" note
        val index = ArrayList<IndexEntry>()
        try {
            ZipFile(zipFile).use { zf ->
                val entries = zf.entries().toList()
                val prefix = commonPrefix(entries.map { it.name })
                // map entries to target files first (zip-slip protection, skip folders)
                // the same path twice in the zip (also only differing in upper/lower case, which is the same
                // file on phone storage): the last one wins, like a normal unzip
                val byPath = LinkedHashMap<String, Pair<java.util.zip.ZipEntry, Pair<String, File>>>()
                for (e in entries) {
                    val name = e.name.replace('\\', '/').removePrefix(prefix).trimStart('/')
                    if (name.isEmpty()) continue
                    val out = File(root, name).canonicalFile
                    if (!out.path.startsWith(root.path + File.separator)) continue
                    if (e.isDirectory) { out.mkdirs(); continue }
                    val key = name.lowercase()
                    byPath.remove(key)
                    byPath[key] = e to (name to out)
                }
                val jobs = ArrayList<Pair<java.util.zip.ZipEntry, Pair<String, File>>>()
                for ((e, target) in byPath.values) {
                    index.add(IndexEntry(target.first, e.size, e.crc))
                    if (only == null || target.first in only) jobs.add(e to target)
                }

                // enough space for what will be written? (files that already exist are overwritten)
                val need = jobs.sumOf { (e, t) -> maxOf(0L, e.size - (if (t.second.exists()) t.second.length() else 0L)) }
                val free = root.usableSpace
                if (need + SPACE_RESERVE > free)
                    throw CacheException("Not enough free space to unpack.\nNeeded: ${fmt(need + SPACE_RESERVE)}, free: ${fmt(free)}.")

                val totalBytes = jobs.sumOf { maxOf(it.first.size, 0L) }.coerceAtLeast(1L)
                var written = 0L
                var lastPct = -1
                val buf = ByteArray(256 * 1024)
                for ((e, target) in jobs) {
                    coroutineContext.ensureActive()
                    val (name, out) = target
                    out.parentFile?.mkdirs()
                    val crc = java.util.zip.CRC32()
                    var len = 0L
                    zf.getInputStream(e).use { input ->
                        FileOutputStream(out).use { o ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                o.write(buf, 0, n)
                                crc.update(buf, 0, n)
                                len += n
                                written += n
                                val pct = ((written * 100) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) { lastPct = pct; withContext(Dispatchers.Main) { onProgress(pct) } }
                            }
                        }
                    }
                    if ((e.size >= 0 && len != e.size) || (e.crc >= 0 && crc.value != e.crc)) {
                        android.util.Log.e("EndlessCache", "zip entry damaged: $name (size $len/${e.size}, crc ${crc.value}/${e.crc})")
                        zipFile.delete()
                        throw CacheException("The downloaded file is damaged ($name).\nPress PLAY to download it again.")
                    }
                }
            }
        } catch (e: CacheException) {
            throw e
        } catch (e: java.util.zip.ZipException) {
            zipFile.delete() // broken download: get it again next time
            throw CacheException("The downloaded file is damaged. Press PLAY to download it again.")
        } catch (e: IOException) {
            throw CacheException("Unpacking failed: ${e.message ?: "storage error"}.\nCheck free space and try again.")
        }
        index
    }

    /**
     * Reads EVERY unpacked file back from the storage and checks it:
     *  - the file exists and has the right size
     *  - its content has the same CRC-32 as in the zip (catches storage write errors)
     *  - every .img archive (VER2) has a valid directory: all its entries lie inside the file
     */
    suspend fun verify(gameDir: File, entries: List<IndexEntry>, onProgress: (Int) -> Unit): Report =
        withContext(Dispatchers.IO) {
        val bad = ArrayList<String>()
        val damaged = ArrayList<String>()
        val total = entries.sumOf { maxOf(it.size, 0L) }.coerceAtLeast(1L)
        var done = 0L
        var lastPct = -1
        val buf = ByteArray(1024 * 1024)
        for (en in entries) {
            coroutineContext.ensureActive()
            val f = File(gameDir, en.path)
            if (!f.isFile || (en.size >= 0 && f.length() != en.size)) {
                bad.add(en.path); done += maxOf(en.size, 0L); continue
            }
            val crc = java.util.zip.CRC32()
            try {
                f.inputStream().use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        crc.update(buf, 0, n)
                        done += n
                        val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) { lastPct = pct; withContext(Dispatchers.Main) { onProgress(pct) } }
                    }
                }
            } catch (e: IOException) { bad.add(en.path); continue }
            if (en.crc >= 0 && crc.value != en.crc) { bad.add(en.path); continue }
            if (en.path.endsWith(".img", ignoreCase = true)) imgProblem(f)?.let { problem ->
                android.util.Log.e("EndlessCache", "damaged archive ${en.path}: $problem")
                damaged.add("${en.path} ($problem)")
            }
        }
        withContext(Dispatchers.Main) { onProgress(100) }
        Report(bad, damaged)
    }

    /**
     * Checks the directory of a GTA SA archive (VER2): header, entry count, and that every entry starts inside
     * the file. Returns a short description of the problem, or null if the archive is fine / not a VER2 archive.
     */
    internal fun imgProblem(f: File): String? = try {
        java.io.RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            if (len < 8) return@use "file too small"
            val head = ByteArray(8); raf.readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "VER2") return@use null   // other format: not checked
            val count = (head[4].toLong() and 0xFF) or ((head[5].toLong() and 0xFF) shl 8) or
                ((head[6].toLong() and 0xFF) shl 16) or ((head[7].toLong() and 0xFF) shl 24)
            if (count < 0 || count > 200_000) return@use "bad entry count $count"
            if (8 + count * 32 > len) return@use "directory is cut off"
            val dir = ByteArray((count * 32).toInt()); raf.readFully(dir)
            for (i in 0 until count.toInt()) {
                val p = i * 32
                val offset = (dir[p].toLong() and 0xFF) or ((dir[p + 1].toLong() and 0xFF) shl 8) or
                    ((dir[p + 2].toLong() and 0xFF) shl 16) or ((dir[p + 3].toLong() and 0xFF) shl 24)
                val s1 = (dir[p + 4].toLong() and 0xFF) or ((dir[p + 5].toLong() and 0xFF) shl 8)
                val s2 = (dir[p + 6].toLong() and 0xFF) or ((dir[p + 7].toLong() and 0xFF) shl 8)
                val sectors = maxOf(s1, s2)
                // the last file in an archive is often not padded to a full 2048-byte sector: allow one sector less
                if (sectors > 0 && (offset * 2048 >= len || (offset + sectors - 1) * 2048 > len)) {
                    val n = String(dir, p + 8, 24, Charsets.US_ASCII).substringBefore('\u0000')
                    return@use "entry \"$n\" lies outside the file"
                }
            }
            null
        }
    } catch (e: Exception) { "cannot be read" }

    /** All checks passed: remember the file list for the quick check before every start, delete the zip. */
    fun finish(zipFile: File, gameDir: File, entries: List<IndexEntry>, damagedArchives: List<String>) {
        try {
            File(gameDir, INDEX_NAME).writeText(entries.joinToString("\n") { "${it.path}\t${it.size}\t${it.crc}" })
        } catch (e: Exception) { }
        try {
            val note = File(gameDir, DAMAGED_NAME)
            if (damagedArchives.isEmpty()) note.delete() else note.writeText(damagedArchives.joinToString("\n"))
        } catch (e: Exception) { }
        zipFile.delete()
        workDir(gameDir).deleteRecursively()
    }

    /** ENDLESS: true if the list of installed cache files (path, size, CRC-32) exists – needed for per-file updates. */
    fun hasIndex(gameDir: File): Boolean = File(gameDir, INDEX_NAME).let { it.isFile && it.length() > 0 }

    /** ENDLESS: installed cache files by lower-case path. */
    fun readIndex(gameDir: File): LinkedHashMap<String, IndexEntry> {
        val out = LinkedHashMap<String, IndexEntry>()
        try {
            File(gameDir, INDEX_NAME).forEachLine { line ->
                val p = line.split('\t')
                if (p.size < 3) return@forEachLine
                val size = p[1].toLongOrNull() ?: return@forEachLine
                val crc = p[2].toLongOrNull() ?: return@forEachLine
                out[p[0].lowercase()] = IndexEntry(p[0], size, crc)
            }
        } catch (e: Exception) { }
        return out
    }

    /** ENDLESS: saves the file list (written to a temp file first, so it is never half written). */
    fun writeIndex(gameDir: File, entries: Collection<IndexEntry>) {
        try {
            val tmp = File(gameDir, "$INDEX_NAME.tmp")
            tmp.writeText(entries.joinToString("\n") { "${it.path}\t${it.size}\t${it.crc}" })
            val idx = File(gameDir, INDEX_NAME)
            if (!tmp.renameTo(idx)) { idx.delete(); tmp.renameTo(idx) }
        } catch (e: Exception) { }
    }

    /** Forget the file list (the next start then relies on the basic file check / a new download). */
    fun clearIndex(gameDir: File) { File(gameDir, INDEX_NAME).delete() }

    /** Text for the player if the cache on the server contains damaged archives, else null. */
    fun damagedMessage(gameDir: File): String? {
        val note = File(gameDir, DAMAGED_NAME)
        if (!note.isFile) return null
        val list = try { note.readLines().filter { it.isNotBlank() } } catch (e: Exception) { emptyList() }
        return "These game files are damaged on the server:\n" + list.take(3).joinToString("\n") +
            "\n\nThe game would crash while loading the map. Please contact support."
    }

    // files the game itself writes or the launcher deletes: never part of the quick check
    internal val MUTABLE_NAMES = setOf("settings.ini", "cinfo.bin", "minfo.bin", "gta_sa.set", "adjustable.cfg")
    private val CHECKED_EXT = setOf("img", "dat", "ide", "ipl", "txd", "dff", "col", "scm", "ifp", "fxp", "zon", "ttf", "cfg")

    /**
     * Fast check before every start (size + existence of every game data file from the last unpack).
     * Returns the paths that are missing or changed. Empty if there is no file list (old install).
     */
    fun quickCheck(gameDir: File): List<String> {
        val idx = File(gameDir, INDEX_NAME)
        if (!idx.isFile) return emptyList()
        val out = ArrayList<String>()
        try {
            idx.forEachLine { line ->
                val p = line.split('\t')
                if (p.size < 3) return@forEachLine
                val path = p[0]
                val size = p[1].toLongOrNull() ?: return@forEachLine
                val fileName = path.substringAfterLast('/').lowercase()
                val ext = fileName.substringAfterLast('.', "")
                val checked = fileName !in MUTABLE_NAMES &&
                    (ext in CHECKED_EXT || (ext == "txt" && path.startsWith("texdb/", ignoreCase = true)))
                if (!checked) return@forEachLine
                val f = File(gameDir, path)
                if (!f.isFile || (size >= 0 && f.length() != size)) out.add(path)
            }
        } catch (e: Exception) { }
        return out
    }

    /**
     * If every entry sits inside the same top folder that is not part of the game layout
     * (e.g. "files/" or "com.rockstargames.gtasa/files/"), strip it so SAMP/, texdb/... land in the game folder.
     */
    internal fun commonPrefix(names: List<String>): String {
        val gameDirs = setOf("samp", "texdb", "data", "audio", "models", "anim", "text")
        var prefix = ""
        while (true) {
            val rest = names.map { it.replace('\\', '/').removePrefix(prefix) }.filter { it.isNotEmpty() }
            if (rest.isEmpty()) return prefix
            val first = rest.map { it.substringBefore('/', "") }
            val top = first.firstOrNull() ?: return prefix
            if (top.isEmpty() || first.any { it != top } || top.lowercase() in gameDirs) return prefix
            prefix += "$top/"
        }
    }

    fun fmt(bytes: Long): String = when {
        bytes >= 1_073_741_824 -> String.format(java.util.Locale.US, "%.2fGB", bytes / 1_073_741_824.0)
        else -> String.format(java.util.Locale.US, "%.2fMB", bytes / 1_048_576.0)
    }
}
