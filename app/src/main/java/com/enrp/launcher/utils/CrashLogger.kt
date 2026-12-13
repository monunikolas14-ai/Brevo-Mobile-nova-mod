package com.enrp.launcher.utils

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.enrp.launcher.endless.EndlessCacheDownloader
import java.io.File
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ENRP: collects everything needed to find out why the game crashed and puts it into ONE .txt file.
 *
 * Files (in the game folder = getExternalFilesDir(null), fallback: filesDir):
 *  - log.txt          written by the game (cpp/multiplayer/main.cpp Log): every file opened while "Loading Map", errors
 *  - crash_log.txt    written by the game's crash handler: signal, last file, last model, registers, backtrace
 *  - java_crash.txt   written by [install]: uncaught Java/Kotlin exceptions (launcher and game UI)
 *  - *_prev.txt       the same files from the session before ([rotateBeforeLaunch] runs on every PLAY)
 * The report also contains device info, why Android says the app last closed (Android 11+), the result of the
 * game file check and the app's own logcat.
 *
 * Nothing here may crash the launcher – every step is guarded.
 */
object CrashLogger {

    private const val LOG = "log.txt"
    private const val CRASH = "crash_log.txt"
    private const val JAVA_CRASH = "java_crash.txt"
    private val SESSION_FILES = listOf(LOG, CRASH, JAVA_CRASH)

    private const val PREFS = "enrp_crash_logger"
    private const val KEY_SEEN = "seen_crash_time"
    private const val KEY_CLEARED = "cleared_time"   // crashes before "Clear" are not shown again

    private val installed = AtomicBoolean(false)

    // ---------------------------------------------------------------- folders

    private fun gameDir(ctx: Context): File? = try { ctx.getExternalFilesDir(null) } catch (e: Exception) { null }

    /** Every folder a log can be in (the game writes to the game folder, very early crashes to filesDir). */
    private fun logDirs(ctx: Context): List<File> = listOfNotNull(gameDir(ctx), ctx.filesDir).distinct()

    private fun prevName(name: String) = name.removeSuffix(".txt") + "_prev.txt"

    /** The newest non-empty copy of [name] across [logDirs]. */
    private fun newest(ctx: Context, name: String): File? =
        logDirs(ctx).map { File(it, name) }.filter { it.isFile && it.length() > 0 }.maxByOrNull { it.lastModified() }

    // ---------------------------------------------------------------- Java crashes

    /** Catches uncaught Java/Kotlin exceptions in this process and writes them to java_crash.txt. Safe to call often. */
    fun install(ctx: Context) {
        if (!installed.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val dir = gameDir(app) ?: app.filesDir
                File(dir, JAVA_CRASH).appendText(
                    "\n===== JAVA CRASH ${stamp(System.currentTimeMillis())} | thread: ${thread.name} =====\n$sw\n"
                )
            } catch (_: Throwable) { }
            previous?.uncaughtException(thread, error)
        }
    }

    // ---------------------------------------------------------------- sessions

    /** Called on every PLAY, right before the game starts: the last session's logs become *_prev.txt. */
    fun rotateBeforeLaunch(ctx: Context) {
        for (dir in logDirs(ctx)) for (name in SESSION_FILES) {
            try {
                val cur = File(dir, name)
                if (!cur.isFile) continue
                val prev = File(dir, prevName(name))
                prev.delete()
                if (cur.length() == 0L || !cur.renameTo(prev)) cur.delete()
            } catch (_: Exception) { }
        }
    }

    /** Deletes every log file. */
    fun clear(ctx: Context) {
        for (dir in logDirs(ctx)) for (name in SESSION_FILES) {
            try { File(dir, name).delete(); File(dir, prevName(name)).delete() } catch (_: Exception) { }
        }
        File(ctx.cacheDir, "logs").deleteRecursively()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_CLEARED, System.currentTimeMillis()).apply()
    }

    fun hasAnyLog(ctx: Context): Boolean =
        SESSION_FILES.any { newest(ctx, it) != null || newest(ctx, prevName(it)) != null }

    // ---------------------------------------------------------------- last crash summary

    class CrashSummary(val time: Long, val text: String)

    /** The most recent crash we know about, or null. Short text for the settings screen. */
    fun lastCrash(ctx: Context): CrashSummary? {
        val found = ArrayList<CrashSummary>()

        newest(ctx, CRASH)?.let { f ->
            val sig = Regex("SIG[A-Z]+").find(tail(f, 16 * 1024))?.value
            found += CrashSummary(f.lastModified(), "The game crashed" + (sig?.let { " ($it)" } ?: "") + ".")
        }
        newest(ctx, JAVA_CRASH)?.let { f ->
            val ex = Regex("""^([\w.$]+(Exception|Error))""", RegexOption.MULTILINE).find(tail(f, 16 * 1024))?.value
            found += CrashSummary(f.lastModified(), "The app crashed" + (ex?.let { " (${it.substringAfterLast('.')})" } ?: "") + ".")
        }
        if (Build.VERSION.SDK_INT >= 30) {
            exitInfos(ctx, 1).firstOrNull()?.let { e ->
                if (e.reason in BAD_REASONS) found += CrashSummary(e.timestamp, reasonText(e))
            }
        }
        val cleared = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_CLEARED, 0L)
        return found.filter { it.time > cleared }.maxByOrNull { it.time }
    }

    /** True if there is a crash the player has not looked at in Settings yet (red dot on the button). */
    fun hasUnseenCrash(ctx: Context): Boolean {
        val c = lastCrash(ctx) ?: return false
        return c.time > ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_SEEN, 0L)
    }

    fun markSeen(ctx: Context) {
        val t = lastCrash(ctx)?.time ?: System.currentTimeMillis()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_SEEN, t).apply()
    }

    // ---------------------------------------------------------------- report

    fun reportFileName(): String =
        "ENRP_log_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date()) + ".txt"

    /** Builds the full report. Slow (reads files + logcat) – call it off the main thread. */
    fun buildReport(ctx: Context): String = buildString {
        appendLine("ENRP CRASH REPORT")
        appendLine("Created: ${stamp(System.currentTimeMillis())}")
        appendLine("Send this file to support (Discord / Telegram) together with a short description of what happened.")

        section("DEVICE")
        safe(this) { appendDeviceInfo(ctx, this) }

        section("LAST CRASH (short)")
        appendLine(lastCrash(ctx)?.let { "${stamp(it.time)} – ${it.text}" } ?: "No crash recorded.")

        section("WHY ANDROID CLOSED THE APP (last 5 times)")
        safe(this) { appendExitInfo(ctx, this) }

        section("GAME FILE CHECK")
        safe(this) { appendFileCheck(ctx, this) }

        appendFile(ctx, CRASH, "GAME CRASH LOG (crash_log.txt)", 256 * 1024)
        appendFile(ctx, JAVA_CRASH, "JAVA CRASH LOG (java_crash.txt)", 128 * 1024)
        appendFile(ctx, LOG, "GAME LOG – LAST SESSION (log.txt)", 1536 * 1024)
        appendFile(ctx, prevName(CRASH), "GAME CRASH LOG – SESSION BEFORE", 128 * 1024)
        appendFile(ctx, prevName(JAVA_CRASH), "JAVA CRASH LOG – SESSION BEFORE", 64 * 1024)
        appendFile(ctx, prevName(LOG), "GAME LOG – SESSION BEFORE (end)", 256 * 1024)

        section("LOGCAT (this app only, newest at the bottom)")
        safe(this) { append(readLogcat()) }

        appendLine()
        appendLine("===== END OF REPORT =====")
    }

    private fun StringBuilder.section(title: String) {
        appendLine()
        appendLine("==================== $title ====================")
    }

    private fun StringBuilder.appendFile(ctx: Context, name: String, title: String, maxBytes: Int) {
        section(title)
        val f = newest(ctx, name)
        if (f == null) { appendLine("(no file)"); return }
        appendLine("File: ${f.absolutePath} | ${f.length()} bytes | changed ${stamp(f.lastModified())}")
        if (f.length() > maxBytes) appendLine("(file is large – only the last ${maxBytes / 1024} KB are included)")
        appendLine(tail(f, maxBytes))
    }

    private inline fun safe(sb: StringBuilder, block: () -> Unit) {
        try { block() } catch (e: Throwable) { sb.appendLine("(could not read: ${e.javaClass.simpleName}: ${e.message})") }
    }

    private fun appendDeviceInfo(ctx: Context, sb: StringBuilder) {
        val pm = ctx.packageManager
        val pi = pm.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        sb.appendLine("App: ${ctx.packageName} ${pi.versionName} (code $code)")
        sb.appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}, board ${Build.BOARD}, hw ${Build.HARDWARE})")
        if (Build.VERSION.SDK_INT >= 31) sb.appendLine("SoC: ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")
        sb.appendLine("CPU ABIs: ${Build.SUPPORTED_ABIS.joinToString()}  | 64-bit: ${Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()}")

        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        sb.appendLine("RAM: total ${mb(mi.totalMem)}, free now ${mb(mi.availMem)}, low-memory limit ${mb(mi.threshold)}" +
            if (mi.lowMemory) "  <-- PHONE IS LOW ON MEMORY" else "")
        sb.appendLine("App memory class: ${am.memoryClass} MB (large heap ${am.largeMemoryClass} MB)")

        gameDir(ctx)?.let {
            val st = StatFs(it.path)
            sb.appendLine("Game folder: ${it.absolutePath}")
            sb.appendLine("Storage: free ${mb(st.availableBytes)} of ${mb(st.totalBytes)}" +
                if (st.availableBytes < 300L * 1024 * 1024) "  <-- LOW STORAGE" else "")
        } ?: sb.appendLine("Game folder: NOT AVAILABLE (external storage not mounted)")
    }

    private fun appendExitInfo(ctx: Context, sb: StringBuilder) {
        if (Build.VERSION.SDK_INT < 30) { sb.appendLine("(needs Android 11 or newer)"); return }
        val list = exitInfos(ctx, 5)
        if (list.isEmpty()) { sb.appendLine("(nothing recorded)"); return }
        for (e in list) {
            sb.appendLine("${stamp(e.timestamp)} – ${reasonText(e)}")
            sb.appendLine("    reason=${e.reason} status=${e.status} importance=${e.importance} " +
                "pss=${e.pss / 1024}MB rss=${e.rss / 1024}MB process=${e.processName}")
            e.description?.takeIf { it.isNotBlank() }?.let { sb.appendLine("    description: $it") }
            // ANR traces are plain text; native crash traces (Android 12+) are binary – not included
            if (e.reason == ApplicationExitInfo.REASON_ANR) {
                try {
                    e.traceInputStream?.bufferedReader()?.use { r ->
                        r.lineSequence().take(120).forEach { sb.appendLine("    | $it") }
                    }
                } catch (_: Exception) { }
            }
        }
    }

    private fun appendFileCheck(ctx: Context, sb: StringBuilder) {
        val root = gameDir(ctx) ?: run { sb.appendLine("(game folder not available)"); return }
        val missing = EndlessCacheDownloader.quickCheck(root)
        sb.appendLine(if (missing.isEmpty()) "All checked game files are present with the right size."
                      else "MISSING OR CHANGED (${missing.size}): " + missing.take(30).joinToString())
        EndlessCacheDownloader.damagedMessage(root)?.let { sb.appendLine("DAMAGED: $it") }
        // the archives "Loading Map" opens
        for (dirName in listOf("texdb", "SAMP")) {
            val dir = root.listFiles()?.firstOrNull { it.isDirectory && it.name.equals(dirName, true) } ?: run {
                sb.appendLine("$dirName/: MISSING"); null
            } ?: continue
            dir.listFiles()?.filter { it.isFile && (it.name.endsWith(".img", true) || dir.name.equals("SAMP", true)) }
                ?.sortedBy { it.name.lowercase() }
                ?.forEach { sb.appendLine("  ${dir.name}/${it.name}  ${it.length()} bytes") }
        }
    }

    // ---------------------------------------------------------------- Android exit reasons

    private val BAD_REASONS = setOf(
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
    )

    private fun exitInfos(ctx: Context, max: Int): List<ApplicationExitInfo> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return try {
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                .getHistoricalProcessExitReasons(ctx.packageName, 0, max)
        } catch (e: Exception) { emptyList() }
    }

    @androidx.annotation.RequiresApi(30)
    private fun reasonText(e: ApplicationExitInfo): String = when (e.reason) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "The game crashed (native crash, signal ${e.status} ${signalName(e.status)})."
        ApplicationExitInfo.REASON_CRASH -> "The app crashed (Java exception)."
        ApplicationExitInfo.REASON_ANR -> "The game froze and Android closed it (not responding)."
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android closed the game because the phone ran out of memory (RAM)."
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android closed the game for using too many resources."
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "The app failed to start."
        ApplicationExitInfo.REASON_SIGNALED -> "The process was killed (signal ${e.status} ${signalName(e.status)})."
        ApplicationExitInfo.REASON_EXIT_SELF -> "The game closed itself (exit code ${e.status})."
        ApplicationExitInfo.REASON_USER_REQUESTED -> "Closed by the player (force stop / recent apps)."
        ApplicationExitInfo.REASON_USER_STOPPED -> "Stopped by the player."
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "A required component died."
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "Closed after a permission change."
        else -> "Closed (reason ${e.reason})."
    }

    private fun signalName(s: Int) = when (s) {
        4 -> "SIGILL"; 6 -> "SIGABRT"; 7 -> "SIGBUS"; 8 -> "SIGFPE"; 9 -> "SIGKILL"; 11 -> "SIGSEGV"; 15 -> "SIGTERM"
        else -> ""
    }

    // ---------------------------------------------------------------- logcat

    private fun readLogcat(): String {
        val p = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "3000").redirectErrorStream(true).start()
        val out = StringBuilder()
        val reader = Thread {
            try { p.inputStream.bufferedReader().useLines { lines -> lines.forEach { out.appendLine(it) } } } catch (_: Exception) { }
        }
        reader.start()
        if (!p.waitFor(6, TimeUnit.SECONDS)) p.destroy()
        reader.join(2000)
        return if (out.isEmpty()) "(logcat is empty or not readable on this phone)\n" else out.toString()
    }

    // ---------------------------------------------------------------- saving / sharing

    /**
     * Android 10+: saves straight to Download/ENRP/ (no permission needed). Returns a short path for the toast,
     * or null if this Android version needs the file picker ([writeTo]).
     */
    fun saveToDownloads(ctx: Context, report: String, fileName: String): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ENRP")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create the file in Downloads")
        try {
            resolver.openOutputStream(uri)?.use { it.write(report.toByteArray()) }
                ?: throw IllegalStateException("Could not open the file in Downloads")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) { }
            throw e
        }
        return "Download/ENRP/$fileName"
    }

    /** For the file picker (Android 8–9). */
    fun writeTo(ctx: Context, uri: Uri, report: String) {
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(report.toByteArray()) }
            ?: throw IllegalStateException("Could not write the file")
    }

    /** Share sheet (Discord, Telegram, e-mail …). */
    fun shareIntent(ctx: Context, report: String, fileName: String): Intent {
        val dir = File(ctx.cacheDir, "logs").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, fileName).apply { writeText(report) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".provider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "BREVO crash log")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Send log file")
    }

    // ---------------------------------------------------------------- helpers

    private fun tail(f: File, maxBytes: Int): String = try {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            val start = (len - maxBytes).coerceAtLeast(0)
            raf.seek(start)
            val buf = ByteArray((len - start).toInt())
            raf.readFully(buf)
            var text = String(buf, Charsets.UTF_8)
            if (start > 0) text = text.substringAfter('\n', text)   // don't start in the middle of a line
            text
        }
    } catch (e: Exception) { "(could not read ${f.name}: ${e.message})" }

    private fun mb(bytes: Long) = "${bytes / (1024 * 1024)} MB"

    fun stamp(t: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(t))
}
