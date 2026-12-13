package com.enrp.game.core

import android.app.Application
import android.content.Context
import android.os.Process
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipFile

/**
 * ENRP: safe loader for the game's native libraries (libSCAnd, libOpenAL, libGTASA, libbass, libmultiplayer).
 *
 * Why: crash report 2026-11-14 (Redmi 13C 5G, MT6835): SIGILL at libSCAnd.so+0x117158 on every game start.
 * The instruction at that offset in our libSCAnd.so is a plain `b` (valid on every arm64 CPU), so the code
 * the phone executed was not the code we ship. A native crash can't be caught, so we check and repair
 * BEFORE the libraries are loaded:
 *
 *  1. Every game library installed on the phone is compared (size + CRC-32) with the copy inside the APK.
 *  2. A library that is missing or different is extracted from the APK into a private folder, checked
 *     again, and loaded from there (System.load). The linker matches libraries by soname, so libGTASA's
 *     DT_NEEDED "libSCAnd.so" uses the good copy that is already loaded.
 *  3. A marker file is written before the game starts and deleted once all libraries loaded. If the
 *     marker is still there on the next start, the last start died inside a library, so this time ALL
 *     libraries come from fresh private copies (new file, new memory pages).
 *  4. If that also died, [prepare] returns [Status.KEEPS_CRASHING] and the launcher shows a message
 *     instead of crashing the game again and again.
 *
 * This class must NOT touch Samp/GTASA: accessing them loads the game libraries.
 */
object NativeLibs {
    private const val TAG = "ENRP-NativeLibs"
    private const val MARKER = "native_load.pending"

    enum class Status { OK, APK_DAMAGED, KEEPS_CRASHING }

    /** library name -> absolute path for System.load, or "" for System.loadLibrary. Order = load order. */
    @Volatile private var plan: LinkedHashMap<String, String>? = null
    @Volatile private var markerFile: File? = null
    @Volatile var lastProblem: String = ""
        private set

    private fun abi() = if (Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"

    /** Dependencies first: libGTASA needs libSCAnd + libOpenAL (+ libImmEmulatorJ on 32-bit). */
    private fun gameLibs(): List<String> =
        if (Process.is64Bit()) listOf("SCAnd", "OpenAL64", "GTASA", "bass", "multiplayer")
        else listOf("SCAnd", "ImmEmulatorJ", "OpenAL32", "GTASA", "bass", "multiplayer")

    private fun marker(ctx: Context) = File(ctx.noBackupFilesDir, MARKER)

    private fun failedStarts(ctx: Context): Int =
        try { marker(ctx).takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() ?: 0 } catch (e: Exception) { 0 }

    /** Call right before starting the game activity. */
    @JvmStatic
    fun markLaunching(ctx: Context) {
        val m = marker(ctx.applicationContext)
        try { m.writeText((failedStarts(ctx) + 1).toString()) } catch (e: Exception) { Log.w(TAG, "marker: $e") }
        markerFile = m
    }

    /** "Try again" after the KEEPS_CRASHING message. */
    @JvmStatic
    fun resetFailures(ctx: Context) {
        try { marker(ctx.applicationContext).delete() } catch (e: Exception) { }
    }

    /** Checks / repairs the libraries. Slow (reads ~20 MB): call it on a background thread. */
    @JvmStatic
    @Synchronized
    fun prepare(context: Context): Status {
        val ctx = context.applicationContext
        markerFile = marker(ctx)
        val failed = failedStarts(ctx)
        val fresh = failed > 0          // last start died while loading -> use fresh private copies
        val info = ctx.applicationInfo
        val apks = listOfNotNull(info.sourceDir) + (info.splitSourceDirs?.toList() ?: emptyList())
        val libDir = File(info.nativeLibraryDir ?: "")
        val version = try {
            PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
        } catch (e: Exception) { 0L }
        val base = File(ctx.noBackupFilesDir, "native")
        // copies are per app version; after "fresh" copies, the next start reuses them
        val outDir = File(base, "$version")
        base.listFiles()?.filter { it.name != outDir.name }?.forEach { it.deleteRecursively() }
        if (fresh) outDir.deleteRecursively()

        val result = LinkedHashMap<String, String>()
        val zips = apks.mapNotNull { p -> try { ZipFile(p) } catch (e: Exception) { Log.w(TAG, "open $p: $e"); null } }
        try {
            for (name in gameLibs()) {
                val file = "lib$name.so"
                val path = "lib/${abi()}/$file"
                val zip = zips.firstOrNull { it.getEntry(path) != null }
                val entry = zip?.getEntry(path)
                val installed = File(libDir, file)
                if (zip == null || entry == null) {
                    // not packed for this ABI (e.g. ImmEmulatorJ on 64-bit) - load only if the system has it
                    if (installed.isFile) result[name] = ""
                    continue
                }
                if (!fresh && installed.isFile && installed.length() == entry.size && crc(installed) == entry.crc) {
                    result[name] = ""            // installed copy is exactly what we ship
                    continue
                }
                val copy = File(outDir, file)
                if (!(copy.isFile && copy.length() == entry.size && crc(copy) == entry.crc)) {
                    outDir.mkdirs()
                    copy.setWritable(true); copy.delete()
                    val tmp = File(outDir, "$file.tmp")
                    val c = CRC32()
                    zip.getInputStream(entry).use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                val n = input.read(buf); if (n < 0) break
                                c.update(buf, 0, n); out.write(buf, 0, n)
                            }
                            out.fd.sync()
                        }
                    }
                    if (tmp.length() != entry.size || c.value != entry.crc) {
                        tmp.delete()
                        lastProblem = "$file is damaged inside the installed app"
                        Log.e(TAG, lastProblem)
                        return Status.APK_DAMAGED
                    }
                    if (!tmp.renameTo(copy)) { tmp.delete(); throw IllegalStateException("rename $file") }
                }
                copy.setReadOnly()               // Android 14+ requires loaded code files to be read-only
                Log.w(TAG, "$file: using private copy (installed copy ${if (installed.isFile) "differs" else "missing"}, fresh=$fresh)")
                result[name] = copy.absolutePath
            }
        } catch (e: Exception) {
            Log.e(TAG, "prepare failed, falling back to normal loading", e)
            plan = null
            return if (failed >= 2) Status.KEEPS_CRASHING else Status.OK
        } finally {
            zips.forEach { try { it.close() } catch (e: Exception) { } }
        }
        plan = result
        if (failed >= 2) {
            lastProblem = "The game stopped $failed times while starting."
            return Status.KEEPS_CRASHING
        }
        return Status.OK
    }

    /** Called from GTASA's static block instead of System.loadLibrary(...). */
    @JvmStatic
    fun loadGameLibs() {
        if (plan == null) {
            // game activity started without the launcher (Android restored it after the process was killed)
            try { currentApp()?.let { prepare(it) } } catch (t: Throwable) { Log.e(TAG, "prepare", t) }
        }
        val p = plan
        if (p == null || !p.containsKey("GTASA")) {
            System.loadLibrary("GTASA")
            System.loadLibrary("bass")
            System.loadLibrary("multiplayer")
        } else {
            for ((name, path) in p) {
                if (path.isEmpty()) System.loadLibrary(name) else System.load(path)
            }
        }
        // all libraries (and their constructors) are in -> this start did not die while loading
        try { (markerFile ?: currentApp()?.let { marker(it) })?.delete() } catch (e: Exception) { }
    }

    private fun currentApp(): Application? = try {
        Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Application
    } catch (t: Throwable) { null }

    private fun crc(f: File): Long {
        val c = CRC32()
        f.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; c.update(buf, 0, n) }
        }
        return c.value
    }
}
