package com.enrp.launcher.endless

/**
 * BREVO MOBILE RP – everything you will want to change lives here.
 */
object EndlessConfig {

    const val BRAND = "BREVO"
    const val BRAND_SUB = "MOBILE RP"
    const val APP_VERSION_LABEL = "v1.0.0 · Brevo Mobile RP"

    /**
     * ENDLESS web API (server/endless-api – Node.js, runs next to MySQL on the game server, HTTPS in front).
     * The address is set in endless.properties (project root) → BuildConfig. The database login is ONLY on that server.
     */
    @JvmField val API_URL: String = com.enrp.game.BuildConfig.ENDLESS_API_URL

    /** INFINIA social app backend: the same API, path /infinia (endless.properties → infiniaUrl, empty = <API_URL>/infinia) */
    @JvmField val INFINIA_URL: String = com.enrp.game.BuildConfig.ENDLESS_INFINIA_URL

    /** The gamemode's player table and its name column (force.pwn). Used to show level/cash/skin and to block taken names. */
    const val GAME_ACCOUNTS_TABLE = "accounts"
    const val GAME_NAME_COLUMN = "Name"

    // ================= DIRECT MYSQL MODE (DEBUG BUILDS ONLY) =================
    /**
     * false (always in release) = the launcher uses the HTTPS web API (EndlessHttpApi / API_URL above).
     * true = a DEBUG build talks to MySQL directly (EndlessDirectDb). Only possible when endless-db.properties
     *        (git-ignored, project root) has enabled=true. A release APK never contains a database login or the
     *        MySQL driver – the public bore.pub tunnel and the password that used to be written here are gone.
     */
    @JvmField val USE_DIRECT_DB: Boolean = com.enrp.game.BuildConfig.ENDLESS_DIRECT_DB

    // debug-only values from endless-db.properties (empty in release builds)
    @JvmField val DB_HOST: String = com.enrp.game.BuildConfig.ENDLESS_DB_HOST
    @JvmField val DB_PORT: Int = com.enrp.game.BuildConfig.ENDLESS_DB_PORT
    @JvmField val DB_NAME: String = com.enrp.game.BuildConfig.ENDLESS_DB_NAME
    @JvmField val DB_USER: String = com.enrp.game.BuildConfig.ENDLESS_DB_USER
    @JvmField val DB_PASS: String = com.enrp.game.BuildConfig.ENDLESS_DB_PASS

    /** How long the auto-login window stays open after PLAY (force.pwn compares launch_until with gettime()). */
    const val LAUNCH_WINDOW_MINUTES = 3

    // ================= GAME FILES (cache) =================
    /**
     * Before "Loading Map" the launcher checks that the game files are on the phone.
     * If they are missing it downloads ONE zip with the whole cache from CACHE_ZIP_URL
     * (download screen with collage + %), unpacks it into Android/data/com.endless.launcher/files/ and starts the game.
     *
     * The zip must contain the files folder content: SAMP/, texdb/, data/, audio/, models/ ...
     * (a single top folder around them, e.g. "files/", is detected and removed automatically).
     * The URL must be a DIRECT download link (opening it in a browser starts the download).
     */
    /**
     * ENDLESS: extra download addresses of the SAME cache.zip, tried when CACHE_ZIP_URL fails (Dropbox limits
     * traffic and sometimes answers with a web page). Recommended: also upload cache.zip to a second host, e.g.
     * a GitHub release asset, Cloudflare R2 public bucket, Google Drive alternative or your own web server, and add it here.
     * Example: listOf("https://github.com/USER/REPO/releases/download/cache9/cache.zip")
     */
    // no backup hosts: only CACHE_ZIP_URL is used
    val CACHE_ZIP_MIRRORS: List<String> = emptyList()

    // ENDLESS: main cache host (new link). Must answer with the cache.zip FILE itself (starts with "PK"), not a download web page.
    const val CACHE_ZIP_URL = "https://github.com/rajatsinghedv-glitch/the-builder/releases/download/V.2/cache.2.zip"
    // old Dropbox link (only add it to CACHE_ZIP_MIRRORS if it holds EXACTLY the same cache.zip):
    // https://www.dropbox.com/scl/fi/ssk8gmpk9mgh70o1l73a0/cache.zip?rlkey=q92y852dekt0fch951aydt4ky&dl=1

    /**
     * Raise this number every time you upload a NEW cache.zip (new skins, cars, maps...).
     * Phones with an older version download the whole cache again once; phones with the same version start directly.
     */
    const val CACHE_VERSION = 1   // ENDLESS: v13 = new cache link (6i4mjw7kgy). v12: cache link 5fkbaqdg6j. v11: interiors fixed (data/maps), admin zone + Military Unit room (gta_int.img, SAMP/ENDLESS_OBJECTS.IDE, SAMP/gta.dat). v10: skins 312-354 + DE vegetation

    /**
     * ENDLESS: per-file updates straight from cache.zip (EndlessCacheUpdater).
     * true = on PLAY the launcher compares the files inside cache.zip on the host with the files on the phone and
     * downloads ONLY the new / changed ones ("UPDATE AVAILABLE – Download size: 10.00 MB").
     * You just upload the new cache.zip – CACHE_VERSION does not have to be raised any more.
     * Needs a host that supports HTTP Range requests; if it doesn't, the whole zip is downloaded when it changed.
     */
    const val AUTO_FILE_UPDATES = true

    /**
     * After unpacking, every .img archive of the cache is checked. If one is broken INSIDE cache.zip
     * (the game would crash on "Loading Map"), true = the player gets a clear message instead of the crash.
     * false = only written to the log (use this if the check ever reports a problem with an archive that works).
     */
    const val BLOCK_DAMAGED_ARCHIVES = true

    /**
     * Optional per-file updates (advanced). false = only the zip above is used.
     * true = also compare with CACHE_BASE_URL/manifest.json every start (made by tools/make_manifest.py).
     */
    const val USE_MANIFEST_UPDATES = false
    const val CACHE_BASE_URL = "https://YOUR-FILE-HOST/endless-cache"

    // ================= LINKS (buttons only; empty "" hides the button) =================
    const val TELEGRAM_URL = ""
    /** ENDLESS: "Support" button (Discord ticket channel, website, ...). Empty = opens Settings > Support */
    const val SUPPORT_URL = "https://discord.gg/89gjNDeqF"
    const val DISCORD_URL = "https://discord.gg/89gjNDeqF"

    // BREVO: maintenance popup on launch. MAINTENANCE = false -> launcher works normally again.
    const val MAINTENANCE = false
    const val MAINTENANCE_TITLE = "Server under maintenance"
    const val MAINTENANCE_TEXT = "Brevo Mobile RP is down for updates and bug fixes. Please check back later."
    const val MAINTENANCE_DISCORD = "https://discord.gg/g3jNGxxbm"
    const val WEBSITE_URL = ""

    // ================= BUILT-IN CONTENT (inside the APK, no website needed) =================
    // EULA / Privacy / Rules texts:  app/src/main/assets/endless/eula.txt, privacy.txt, rules.txt
    const val ASSET_DIR = "endless"

    /** Starting skins taken from force.pwn (SkinMen / SkinMale / cheap SkinsMale shop skins). Character creation checks these. */
    val MALE_SKINS = intArrayOf(46, 6, 7, 8, 16, 17, 25, 30, 31, 51, 57, 135, 247)
    val FEMALE_SKINS = intArrayOf(231, 232)

    const val MAX_CHARACTERS = 3

    // ================= LAUNCHER MUSIC =================
    // Track: app/src/main/res/raw/launcher_music.ogg = endless_music.mp3, 1:27 – 2:08 (41 s), loops seamlessly.
    // The cut is already baked into the file, so the loop window below stays 0 / 0.
    // To use your own track, replace that file (keep the name launcher_music, .ogg or .mp3 – only ONE of them).
    // Loop points larger than the track are ignored automatically (the whole track loops instead).
    // It plays on the launcher screens and the loading screen, and stops when the player has joined the server.
    /** loop only this part of the track (ms). 1:27 = 87_000, 2:08 = 128_000. 0 / 0 = whole track */
    const val MUSIC_LOOP_START_MS = 0
    const val MUSIC_LOOP_END_MS = 0
    const val MUSIC_VOLUME = 0.6f

    /** Money a new character starts with (same as START_CASH in the gamemode). */
    const val START_CASH = 10_000L

    /**
     * The account API still writes 30,000,000 for new characters; the gamemode corrects it on the first join.
     * Until then the character list shows the real starting money instead of 3 crore.
     */
    fun shownCash(level: Int, cash: Long): Long = if (level <= 1 && cash == 30_000_000L) START_CASH else cash

    // ================= MUSIC (phone "Music" app – in-game audio player) =================
    /**
     * Ready-made playlists: name to source. They are loaded again every time the Music app opens.
     *  "trending:<genre>"  this week's trending songs of a genre (empty = all genres)
     *  "search:<text>"     search results
     * Genres: Hip-Hop/Rap, Electronic, Pop, Lo-Fi, Rock, R&B/Soul, Trap, House, Dubstep, Drum & Bass, Latin, Jazz,
     * Ambient, Metal, Alternative, Reggae, Country, Techno, Hyperpop, Dancehall, Soundtrack, World ...
     */
    val MUSIC_PLAYLISTS = listOf(
        "🔥 Trending" to "trending:",
        "🎤 Hip-Hop" to "trending:Hip-Hop/Rap",
        "🚗 Phonk" to "search:phonk",
        "⚡ EDM" to "trending:Electronic",
        "🎶 Pop" to "trending:Pop",
        "🌙 Lo-fi" to "trending:Lo-Fi",
        "🪘 Desi / Punjabi" to "search:punjabi",
        "💪 Workout" to "search:workout",
    )

    data class Server(
        val id: Int,
        val name: String,
        val region: String,
        val ip: String,
        val port: Int,
        val bonus: String?,     // e.g. "X2 BONUS" or null
        val tint: Int,          // card colour (ARGB)
        val comingSoon: Boolean = false   // ENDLESS: shown in the list but cannot be joined yet
    )

    /**
     * ENDLESS: game server address. A host name works (the client resolves it).
     * ⚠ SA-MP is UDP. A trycloudflare.com quick tunnel only forwards HTTP/TCP, so players can NOT join through it.
     *   Use a tunnel that forwards UDP (e.g. playit.gg "UDP" tunnel for port 7777) or a VPS with a public IP,
     *   then put that host / port here.
     */
    val SERVERS = listOf(
        Server(1, "BREVO 01", "ASIA", "188.127.241.74", 2924, "X2 BONUS", 0xFFFF3B5C.toInt()),
        Server(2, "BREVO 02", "ASIA", "188.127.241.74", 3568, null, 0xFFFF7A3D.toInt()),
    )
}
