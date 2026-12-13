package com.enrp.launcher.endless

import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * DIRECT MYSQL mode – DEBUG BUILDS ONLY (endless-db.properties enabled=true → EndlessConfig.USE_DIRECT_DB).
 * Release APKs never use this file: they have no database login and no MySQL driver (see ENDLESS_API_MIGRATION.md).
 *
 * The launcher talks to MySQL itself, with NO web API in between. Same contract as EndlessHttpApi, so the
 * rest of the app (EndlessApi -> Activities) does not change. All functions BLOCK – call them from
 * Dispatchers.IO (EndlessApi already does).
 *
 *  Tables used (endless_schema.sql – created automatically on first connect):
 *    endless_users        launcher accounts (email + password + token)
 *    endless_characters   characters + auto-login window (launch_until / launch_ip / spawn_choice)
 *    endless_server_status online counts written by the gamemode
 *    endless_lastpos      last outdoor position (spawn point "Exit")
 *  Game table (EndlessConfig.GAME_ACCOUNTS_TABLE, default "accounts"): read-only here, for level/cash/skin
 *  and the spawn-point unlocks. A new character is NOT written there – force.pwn's launch check registers
 *  the accounts row on the first join (README section 6), so this layer never needs the gamemode schema.
 *
 * ⚠ In a debug build with this mode on, the DB login is inside that APK. Use a throw-away test DB user.
 * ENDLESS: every call now uses the small connection pool ([pooled]) – before, each launcher call opened a new
 *   MySQL connection (TCP + handshake + auth) through the tunnel.
 */
internal object EndlessDirectDb {

    // ---------------------------------------------------------------- connection

    @Volatile private var driverLoaded = false
    @Volatile private var schemaReady = false

    // ENDLESS: a few connections are kept open and reused (Infinia makes many small calls; opening a new MySQL
    // connection through the tunnel every time took ~1 s per tap).
    private val idle = java.util.concurrent.LinkedBlockingDeque<Connection>()
    private val lastUsed = java.util.concurrent.ConcurrentHashMap<Connection, Long>()

    /** Runs [block] with a pooled connection. A broken connection is closed and not given back. */
    fun <T> pooled(block: (Connection) -> T): T {
        var c: Connection? = null
        while (true) {
            val x = idle.pollFirst() ?: break
            // ENDLESS: a connection used in the last 20 s is trusted without a ping (each ping = 1 tunnel round trip)
            val recent = System.currentTimeMillis() - (lastUsed[x] ?: 0L) < 20_000L
            if (recent || (try { x.isValid(2) } catch (_: Throwable) { false })) { c = x; break }
            lastUsed.remove(x)
            try { x.close() } catch (_: Throwable) {}
        }
        val conn = c ?: connect()
        var ok = false
        try {
            val r = block(conn)
            ok = true
            return r
        } catch (e: java.sql.SQLException) {
            throw e
        } finally {
            val broken = !ok && (try { conn.isClosed || !conn.isValid(1) } catch (_: Throwable) { true })
            if (broken || idle.size >= 4) { lastUsed.remove(conn); try { conn.close() } catch (_: Throwable) {} }
            else { lastUsed[conn] = System.currentTimeMillis(); idle.offerFirst(conn) }
        }
    }

    internal fun connect(): Connection {
        // release builds have no DB login and no driver: never even try
        if (!EndlessConfig.USE_DIRECT_DB || EndlessConfig.DB_HOST.isBlank())
            throw EndlessApi.ApiException("The game service is not available right now. Please try again later.")
        if (!driverLoaded) {
            // packagingOptions strips META-INF/services, so DriverManager can't auto-find the driver -> load it by hand.
            try { Class.forName("com.mysql.jdbc.Driver") }
            catch (e: Throwable) { Class.forName("com.mysql.cj.jdbc.Driver") }
            driverLoaded = true
        }
        val url = "jdbc:mysql://${EndlessConfig.DB_HOST}:${EndlessConfig.DB_PORT}/${EndlessConfig.DB_NAME}" +
            "?useSSL=false&useUnicode=true&characterEncoding=UTF-8&connectTimeout=8000&socketTimeout=15000" +
            "&tcpKeepAlive=true&cachePrepStmts=true"
        val c = DriverManager.getConnection(url, EndlessConfig.DB_USER, EndlessConfig.DB_PASS)
        if (!schemaReady) { ensureSchema(c); schemaReady = true }
        return c
    }

    /** Creates the launcher tables if they are missing (same as endless_schema.sql). Safe to run every start. */
    private fun ensureSchema(c: Connection) {
        val stmts = listOf(
            "CREATE TABLE IF NOT EXISTS endless_users (" +
                "id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, email VARCHAR(190) NOT NULL," +
                "pass_hash VARCHAR(255) NOT NULL, token CHAR(64) NULL, created_at INT NOT NULL DEFAULT 0," +
                "UNIQUE KEY uq_email (email), KEY idx_token (token)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS endless_characters (" +
                "id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, owner_id INT UNSIGNED NOT NULL," +
                "name VARCHAR(24) NOT NULL, sex TINYINT NOT NULL DEFAULT 1, skin SMALLINT NOT NULL DEFAULT 0," +
                "created_at INT NOT NULL DEFAULT 0, launch_ip VARCHAR(45) NULL, launch_until INT NOT NULL DEFAULT 0," +
                "spawn_choice TINYINT NOT NULL DEFAULT 0, UNIQUE KEY uq_name (name), KEY idx_owner (owner_id)" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS endless_server_status (" +
                "id INT NOT NULL PRIMARY KEY, online INT NOT NULL DEFAULT 0, max_players INT NOT NULL DEFAULT 0," +
                "updated_at INT NOT NULL DEFAULT 0) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS endless_lastpos (pid INT NOT NULL PRIMARY KEY, x FLOAT NOT NULL," +
                "y FLOAT NOT NULL, z FLOAT NOT NULL, a FLOAT NOT NULL, updated_at INT NOT NULL DEFAULT 0" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8"
        )
        c.createStatement().use { st -> for (s in stmts) try { st.execute(s) } catch (_: Exception) {} }
        // older table might miss spawn_choice / age / origin; ignore "duplicate column"
        for (col in listOf("spawn_choice TINYINT NOT NULL DEFAULT 0", "age TINYINT NOT NULL DEFAULT 18",
                "origin TINYINT NOT NULL DEFAULT 0")) {
            try { c.createStatement().use { it.execute("ALTER TABLE endless_characters ADD COLUMN $col") } } catch (_: Exception) {}
        }
        // ENDLESS: player reports sent from the launcher (admins answer with /laccept /lreject in game)
        try { c.createStatement().use { it.execute(
            "CREATE TABLE IF NOT EXISTS endless_player_reports (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY," +
            " owner_id INT UNSIGNED NOT NULL, server_id INT NOT NULL DEFAULT 1, reporter VARCHAR(24) NOT NULL," +
            " violator VARCHAR(24) NOT NULL, rule VARCHAR(64) NOT NULL, description TEXT NOT NULL," +
            " proof VARCHAR(255) NOT NULL DEFAULT '', status TINYINT NOT NULL DEFAULT 0, punishment VARCHAR(64) NOT NULL DEFAULT ''," +
            " answer VARCHAR(255) NOT NULL DEFAULT '', admin VARCHAR(24) NOT NULL DEFAULT '', created_at INT NOT NULL DEFAULT 0," +
            " updated_at INT NOT NULL DEFAULT 0, KEY idx_owner (owner_id), KEY idx_status (status)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4") } } catch (_: Exception) {}
        try { InfiniaDirectDb.ensureSchema(c) } catch (_: Exception) {}
        // make sure each configured server has a status row (shown OFFLINE until the gamemode writes it)
        try {
            c.prepareStatement("INSERT IGNORE INTO endless_server_status (id, online, max_players, updated_at)" +
                " VALUES (?, 0, 1000, 0)").use { ps ->
                for (s in EndlessConfig.SERVERS) { ps.setInt(1, s.id); ps.addBatch() }
                ps.executeBatch()
            }
        } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- accounts (endless_users)
    // ENDLESS: same password / token format as server/endless-api (auth.js), so an account works in both modes:
    //   pass_hash = "pbkdf2_sha256$<iter>$<salt b64>$<hash b64>" (old unsalted SHA-256 hashes are accepted + upgraded)
    //   token     = the database keeps SHA-256(token); the phone keeps the token (old raw tokens migrate on first use)

    fun register(email: String, password: String): String {
        val mail = email.trim().lowercase()
        if (mail.isEmpty() || !mail.contains("@") || mail.length > 190) throw EndlessApi.ApiException("Please enter a valid e-mail.")
        if (password.length < 6) throw EndlessApi.ApiException("The password needs at least 6 characters.")
        val token = newToken()
        val passHash = pbkdf2(password)
        return pooled { c ->
            c.prepareStatement("SELECT id FROM endless_users WHERE email=? LIMIT 1").use { ps ->
                ps.setString(1, mail)
                ps.executeQuery().use { if (it.next()) throw EndlessApi.ApiException("This e-mail is already registered.") }
            }
            c.prepareStatement("INSERT INTO endless_users (email, pass_hash, token, created_at) VALUES (?,?,?,?)").use { ps ->
                ps.setString(1, mail)
                ps.setString(2, passHash)
                ps.setString(3, sha256Hex(token))
                ps.setInt(4, now())
                ps.executeUpdate()
            }
            token
        }
    }

    fun login(email: String, password: String): String {
        val mail = email.trim().lowercase()
        val row = pooled<Pair<Int, String>?> { c ->
            c.prepareStatement("SELECT id, pass_hash FROM endless_users WHERE email=? LIMIT 1").use { ps ->
                ps.setString(1, mail)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getInt("id") to (rs.getString("pass_hash") ?: "") else null }
            }
        } ?: throw EndlessApi.ApiException("Wrong e-mail or password.")
        val (ok, upgrade) = verifyPassword(password, row.second)
        if (!ok) throw EndlessApi.ApiException("Wrong e-mail or password.")
        val token = newToken()
        val newHash = if (upgrade) pbkdf2(password) else null
        pooled { c ->
            c.prepareStatement(if (newHash != null) "UPDATE endless_users SET token=?, pass_hash=? WHERE id=?"
                               else "UPDATE endless_users SET token=? WHERE id=?").use { up ->
                up.setString(1, sha256Hex(token))
                if (newHash != null) { up.setString(2, newHash); up.setInt(3, row.first) } else up.setInt(2, row.first)
                up.executeUpdate()
            }
        }
        return token
    }

    internal fun ownerId(c: Connection, token: String): Int {
        val raw = token.trim().lowercase()
        if (!Regex("^[0-9a-f]{64}$").matches(raw)) throw EndlessApi.ApiException("Please sign in again.")
        val hashed = sha256Hex(raw)
        var id = 0
        var stored: String? = null
        c.prepareStatement("SELECT id, token FROM endless_users WHERE token IN (?, ?) LIMIT 1").use { ps ->
            ps.setString(1, hashed); ps.setString(2, raw)
            ps.executeQuery().use { if (it.next()) { id = it.getInt("id"); stored = it.getString("token") } }
        }
        if (id == 0) throw EndlessApi.ApiException("Please sign in again.")
        if (!hashed.equals(stored, ignoreCase = true)) {   // old launcher stored the raw token -> keep only the hash
            c.prepareStatement("UPDATE endless_users SET token=? WHERE id=?").use { it.setString(1, hashed); it.setInt(2, id); it.executeUpdate() }
        }
        return id
    }

    // ---------------------------------------------------------------- characters

    fun characters(token: String): List<EndlessApi.Character> = pooled { c ->
        val owner = ownerId(c, token)
        val out = ArrayList<EndlessApi.Character>()
        c.prepareStatement("SELECT name, sex, skin, age, origin FROM endless_characters WHERE owner_id=? ORDER BY id").use { ps ->
            ps.setInt(1, owner)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val name = rs.getString("name") ?: continue
                    val sex = rs.getInt("sex").let { if (it == 0) 1 else it }
                    val skin = rs.getInt("skin")
                    val game = gameRow(c, name)              // null if not yet in the gamemode table
                    val level = (game?.let { pickLong(it, "level", "plevel", "pexp_level") } ?: 1L).toInt()
                    val cash = game?.let { pickLong(it, "cash", "money", "pmoney", "pcash") } ?: EndlessConfig.START_CASH
                    out.add(EndlessApi.Character(name, sex, skin, level,
                        EndlessConfig.shownCash(level, cash), game != null, rs.getInt("age"), rs.getInt("origin")))
                }
            }
        }
        out
    }

    private val NAME_RX = Regex("^[A-Za-z]{2,16}_[A-Za-z]{2,16}$")

    fun createCharacter(token: String, name: String, sex: Int, skin: Int, age: Int = 18, origin: Int = 0) {
        val nm = name.trim()
        if (!NAME_RX.matches(nm) || nm.length > 24)
            throw EndlessApi.ApiException("Name must be First_Last: English letters only, 2 to 16 each (max 24).")
        val sx = if (sex == 2) 2 else 1
        val pool = if (sx == 2) EndlessConfig.FEMALE_SKINS else EndlessConfig.MALE_SKINS
        val sk = if (skin in pool) skin else pool.random()
        pooled { c ->
            val owner = ownerId(c, token)
            c.autoCommit = false
            try {
                // lock the account row: two quick taps can't create a 4th character
                c.prepareStatement("SELECT id FROM endless_users WHERE id=? FOR UPDATE").use { it.setInt(1, owner); it.executeQuery().close() }
                c.prepareStatement("SELECT COUNT(*) FROM endless_characters WHERE owner_id=?").use { ps ->
                    ps.setInt(1, owner)
                    ps.executeQuery().use {
                        if (it.next() && it.getInt(1) >= EndlessConfig.MAX_CHARACTERS)
                            throw EndlessApi.ApiException("You already have ${EndlessConfig.MAX_CHARACTERS} characters.")
                    }
                }
                c.prepareStatement("SELECT id FROM endless_characters WHERE name=? LIMIT 1").use { ps ->
                    ps.setString(1, nm)
                    ps.executeQuery().use { if (it.next()) throw EndlessApi.ApiException("This name is already taken.") }
                }
                // a name that already has a game account is taken too (otherwise its new owner gets that progress)
                if (gameRow(c, nm) != null) throw EndlessApi.ApiException("This name is already taken.")
                // Only the launcher claim row. force.pwn registers the gamemode "accounts" row on the first join.
                c.prepareStatement("INSERT INTO endless_characters (owner_id, name, sex, skin, created_at," +
                    " launch_until, spawn_choice, age, origin) VALUES (?,?,?,?,?,0,0,?,?)").use { ps ->
                    ps.setInt(1, owner); ps.setString(2, nm); ps.setInt(3, sx); ps.setInt(4, sk); ps.setInt(5, now())
                    ps.setInt(6, age.coerceIn(18, 80)); ps.setInt(7, origin.coerceIn(0, 10))
                    ps.executeUpdate()
                }
                c.commit()
            } catch (e: Throwable) {
                try { c.rollback() } catch (_: Throwable) {}
                if (e is java.sql.SQLIntegrityConstraintViolationException) throw EndlessApi.ApiException("This name is already taken.")
                throw e
            } finally {
                try { c.autoCommit = true } catch (_: Throwable) {}
            }
        }
    }

    /**
     * ENDLESS: "hold a card to delete". Only the launcher row is removed. The game account (accounts table, houses,
     * cars ...) is kept, so the name stays reserved and nobody else can take over that progress.
     */
    fun deleteCharacter(token: String, name: String) {
        val n = pooled { c ->
            val owner = ownerId(c, token)
            c.prepareStatement("DELETE FROM endless_characters WHERE name=? AND owner_id=?").use { ps ->
                ps.setString(1, name); ps.setInt(2, owner); ps.executeUpdate()
            }
        }
        if (n == 0) throw EndlessApi.ApiException("Character not found for this account.")
    }

    // ---------------------------------------------------------------- ENDLESS player reports

    fun createReport(token: String, serverId: Int, reporter: String, violator: String, rule: String,
                     description: String, proof: String): Int = pooled { c ->
        val owner = ownerId(c, token)
        // the reporter must be one of the player's own characters
        c.prepareStatement("SELECT id FROM endless_characters WHERE name=? AND owner_id=? LIMIT 1").use { ps ->
            ps.setString(1, reporter); ps.setInt(2, owner)
            ps.executeQuery().use { if (!it.next()) throw EndlessApi.ApiException("Pick one of your own characters as \"Your name\".") }
        }
        c.prepareStatement("SELECT COUNT(*) FROM endless_player_reports WHERE owner_id=? AND created_at>?").use { ps ->
            ps.setInt(1, owner); ps.setInt(2, now() - 3600)
            ps.executeQuery().use { if (it.next() && it.getInt(1) >= 5) throw EndlessApi.ApiException("Too many reports. Try again in an hour.") }
        }
        c.prepareStatement("INSERT INTO endless_player_reports (owner_id, server_id, reporter, violator, rule," +
            " description, proof, status, created_at, updated_at) VALUES (?,?,?,?,?,?,?,0,?,?)",
            java.sql.Statement.RETURN_GENERATED_KEYS).use { ps ->
            ps.setInt(1, owner); ps.setInt(2, serverId); ps.setString(3, reporter); ps.setString(4, violator)
            ps.setString(5, rule.take(64)); ps.setString(6, description.take(1500)); ps.setString(7, proof.take(255))
            ps.setInt(8, now()); ps.setInt(9, now())
            ps.executeUpdate()
            ps.generatedKeys.use { if (it.next()) it.getInt(1) else 0 }
        }
    }

    fun myReports(token: String): List<EndlessApi.Report> = pooled { c ->
        val owner = ownerId(c, token)
        val out = ArrayList<EndlessApi.Report>()
        c.prepareStatement("SELECT id, reporter, violator, rule, description, proof, status, punishment, answer," +
            " admin, created_at FROM endless_player_reports WHERE owner_id=? ORDER BY id DESC LIMIT 50").use { ps ->
            ps.setInt(1, owner)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(EndlessApi.Report(rs.getInt("id"), rs.getString("reporter") ?: "",
                    rs.getString("violator") ?: "", rs.getString("rule") ?: "", rs.getString("description") ?: "",
                    rs.getString("proof") ?: "", rs.getInt("status"), rs.getString("punishment") ?: "",
                    rs.getString("answer") ?: "", rs.getString("admin") ?: "", rs.getLong("created_at")))
            }
        }
        out
    }

    /** Opens the 3-minute auto-login window for this character (force.pwn Endless_OnLaunchCheck reads it). */
    fun play(token: String, name: String, ipGuess: String?, spawnChoice: Int) {
        val n = pooled { c ->
            val owner = ownerId(c, token)
            val until = now() + EndlessConfig.LAUNCH_WINDOW_MINUTES * 60
            c.prepareStatement("UPDATE endless_characters SET launch_until=?, launch_ip=?, spawn_choice=?" +
                " WHERE name=? AND owner_id=?").use { ps ->
                ps.setInt(1, until)
                if (ipGuess.isNullOrEmpty()) ps.setNull(2, java.sql.Types.VARCHAR) else ps.setString(2, ipGuess)
                ps.setInt(3, spawnChoice.coerceIn(0, 6))
                ps.setString(4, name)
                ps.setInt(5, owner)
                ps.executeUpdate()
            }
        }
        if (n == 0) throw EndlessApi.ApiException("Character not found for this account.")
    }

    // ---------------------------------------------------------------- spawn points

    /**
     * Which spawn cards are unlocked (README section 7). Every check is guarded on its own: if a column does
     * not exist in YOUR accounts table, that card is simply shown locked instead of crashing. "Railway station"
     * (id 2) is always available, so the player can always spawn. Adjust the column names below to match the
     * gamemode if a card should unlock and does not.
     */
    fun spawnOptions(token: String, name: String): EndlessApi.SpawnOptions {
        val open = BooleanArray(7)
        open[EndlessApi.SPAWN_STATION] = true
        var coins = 0L
        var jailed = false
        try {
            pooled { c ->
                ownerId(c, token) // auth only
                val a = gameRow(c, name)
                if (a != null) {
                    coins = pickLong(a, "coins", "pcoins", "donate", "pdonate", "gold") ?: 0L
                    jailed = (pickLong(a, "pjailtime", "jailtime", "pjailed", "jailed", "jail") ?: 0L) > 0L
                    if ((pickLong(a, "pmember", "member", "faction", "pfraction", "fraction") ?: 0L) > 0L)
                        open[EndlessApi.SPAWN_FACTION] = true
                    if ((pickLong(a, "apartment", "papartment", "apart") ?: 0L) > 0L)
                        open[EndlessApi.SPAWN_APARTMENT] = true
                    val hk = pickLong(a, "pphousekey", "phousekey", "housekey", "phouse") ?: 255L
                    val hz = pickLong(a, "phomez", "homez") ?: 255L
                    if (hk != 255L || hz != 255L) open[EndlessApi.SPAWN_HOUSE] = true
                    // Exit point: a saved outdoor position for this account id
                    val pid = pickLong(a, "id", "pid", "playerid", "uid")
                    if (pid != null) try {
                        c.prepareStatement("SELECT 1 FROM endless_lastpos WHERE pid=? LIMIT 1").use { ps ->
                            ps.setLong(1, pid)
                            ps.executeQuery().use { if (it.next()) open[EndlessApi.SPAWN_EXIT] = true }
                        }
                    } catch (_: Exception) {}
                    // Family house
                    val fam = pickLong(a, "family", "pfamily", "familyid", "family_id", "pfamilyid")
                    if (fam != null && fam >= 0) try {
                        c.prepareStatement("SELECT fam_house FROM family_system WHERE id=? LIMIT 1").use { ps ->
                            ps.setLong(1, fam)
                            ps.executeQuery().use { if (it.next() && it.getLong("fam_house") >= 0L) open[EndlessApi.SPAWN_FAMILY] = true }
                        }
                    } catch (_: Exception) {}
                }
            }
        } catch (e: EndlessApi.ApiException) { throw e } catch (_: Exception) {}
        return EndlessApi.SpawnOptions(open, coins, jailed)
    }

    // ---------------------------------------------------------------- server status

    fun servers(): List<EndlessApi.ServerStatus> {
        val online = HashMap<Int, Triple<Int, Int, Boolean>>()
        try {
            pooled { c ->
                c.prepareStatement("SELECT id, online, max_players, updated_at FROM endless_server_status").use { ps ->
                    ps.executeQuery().use { rs ->
                        val fresh = now() - 120   // older than 2 min = OFFLINE
                        while (rs.next()) {
                            online[rs.getInt("id")] = Triple(
                                rs.getInt("online"), rs.getInt("max_players"), rs.getInt("updated_at") >= fresh)
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return EndlessConfig.SERVERS.map { s ->
            val o = online[s.id]
            EndlessApi.ServerStatus(s.id, o?.first ?: 0, o?.second ?: 0, o?.third ?: false)
        }
    }

    /** Direct mode has no API to ask; EndlessApi falls back to the public IP services. */
    fun myIp(): String? = null

    // ---------------------------------------------------------------- helpers

    /** Reads the player's row from the gamemode table (GAME_ACCOUNTS_TABLE) as a lower-cased column->value map. */
    internal fun gameRow(c: Connection, name: String): Map<String, String>? {
        return try {
            c.prepareStatement("SELECT * FROM `${EndlessConfig.GAME_ACCOUNTS_TABLE}` WHERE" +
                " `${EndlessConfig.GAME_NAME_COLUMN}`=? LIMIT 1").use { ps ->
                ps.setString(1, name)
                ps.executeQuery().use { rs -> if (rs.next()) rowToMap(rs) else null }
            }
        } catch (_: Exception) { null }
    }

    private fun rowToMap(rs: ResultSet): Map<String, String> {
        val md = rs.metaData
        val m = HashMap<String, String>(md.columnCount * 2)
        for (i in 1..md.columnCount) m[md.getColumnLabel(i).lowercase()] = rs.getString(i) ?: ""
        return m
    }

    internal fun pickLong(row: Map<String, String>, vararg keys: String): Long? {
        for (k in keys) {
            val v = row[k] ?: continue
            v.trim().toLongOrNull()?.let { return it }
            v.trim().toDoubleOrNull()?.let { return it.toLong() }
        }
        return null
    }

    internal fun now(): Int = (System.currentTimeMillis() / 1000L).toInt()

    private fun newToken(): String {
        val b = ByteArray(32)
        rng.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    private val rng = SecureRandom()
    // same as server/endless-api/src/auth.js. 100,000 is the hard limit of Cloudflare Workers (higher counts are
    // refused there), so a hash written here must never exceed it – otherwise the account could not log in via the Worker.
    private const val PBKDF2_ITER = 100_000

    private fun sha256Hex(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** old direct-mode hash (unsalted) – only used to recognise and upgrade old accounts */
    private fun legacyHash(password: String): String = sha256Hex("endless:$password")

    private fun pbkdf2Raw(password: String, salt: ByteArray, iter: Int, bytes: Int): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, iter, bytes * 8)
        return javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun pbkdf2(password: String): String {
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val b64 = java.util.Base64.getEncoder()
        return "pbkdf2_sha256\$$PBKDF2_ITER\$${b64.encodeToString(salt)}\$${b64.encodeToString(pbkdf2Raw(password, salt, PBKDF2_ITER, 32))}"
    }

    /** (matches, needs upgrade) */
    private fun verifyPassword(password: String, stored: String): Pair<Boolean, Boolean> {
        if (stored.startsWith("pbkdf2_sha256$")) {
            val p = stored.split('$')
            if (p.size != 4) return false to false
            val iter = p[1].toIntOrNull() ?: return false to false
            return try {
                val dec = java.util.Base64.getDecoder()
                val want = dec.decode(p[3])
                val got = pbkdf2Raw(password, dec.decode(p[2]), iter, want.size)
                MessageDigest.isEqual(got, want) to (iter != PBKDF2_ITER)
            } catch (e: Exception) { false to false }
        }
        if (Regex("^[0-9a-fA-F]{64}$").matches(stored))
            return MessageDigest.isEqual(legacyHash(password).toByteArray(), stored.lowercase().toByteArray()) to true
        return false to false
    }
}
