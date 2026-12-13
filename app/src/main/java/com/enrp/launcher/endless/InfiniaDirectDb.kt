package com.enrp.launcher.endless

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.concurrent.ConcurrentHashMap

/**
 * ENDLESS: INFINIA (in-game social app) straight on MySQL.
 *
 * Why: Infinia used the previous developer's Cloudflare Worker (…workers.dev/infinia). That worker checks the
 * login token against ITS OWN database, so with your own database (crmp) every call failed ("Please sign in
 * again" / "Connection problem") – the app looked broken. In direct mode the app now uses the same MySQL
 * connection as the launcher. Every action of InfiniaPanel is implemented here with the same JSON answers.
 *
 * Tables (created automatically, prefix infinia_): profiles, photos, posts, likes, comments, follows, blocks,
 * stories, story_views, messages, reports. Photos are stored as JPEG in infinia_photos.data (MEDIUMBLOB).
 *
 * The account = the character being played. The token + character name are checked against
 * endless_users / endless_characters, so a player can only act as his own characters.
 */
internal object InfiniaDirectDb {

    class Fail(message: String) : Exception(message)

    private const val DAY = 86_400

    fun ensureSchema(c: Connection) {
        val t = " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
        val stmts = listOf(
            "CREATE TABLE IF NOT EXISTS infinia_profiles (user VARCHAR(24) NOT NULL PRIMARY KEY, display VARCHAR(40) NOT NULL DEFAULT ''," +
                " bio VARCHAR(200) NOT NULL DEFAULT '', avatar INT NOT NULL DEFAULT 0, updated_at INT NOT NULL DEFAULT 0)$t",
            "CREATE TABLE IF NOT EXISTS infinia_photos (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, owner VARCHAR(24) NOT NULL," +
                " data MEDIUMBLOB NOT NULL, created_at INT NOT NULL DEFAULT 0, KEY idx_owner (owner))$t",
            "CREATE TABLE IF NOT EXISTS infinia_posts (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, user VARCHAR(24) NOT NULL," +
                " photo INT NOT NULL, caption VARCHAR(600) NOT NULL DEFAULT '', created_at INT NOT NULL DEFAULT 0, KEY idx_user (user))$t",
            "CREATE TABLE IF NOT EXISTS infinia_likes (post_id INT UNSIGNED NOT NULL, user VARCHAR(24) NOT NULL, created_at INT NOT NULL DEFAULT 0," +
                " PRIMARY KEY (post_id, user), KEY idx_user (user))$t",
            "CREATE TABLE IF NOT EXISTS infinia_comments (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, post_id INT UNSIGNED NOT NULL," +
                " user VARCHAR(24) NOT NULL, text VARCHAR(400) NOT NULL, created_at INT NOT NULL DEFAULT 0, KEY idx_post (post_id))$t",
            "CREATE TABLE IF NOT EXISTS infinia_follows (follower VARCHAR(24) NOT NULL, followee VARCHAR(24) NOT NULL," +
                " created_at INT NOT NULL DEFAULT 0, PRIMARY KEY (follower, followee), KEY idx_followee (followee))$t",
            "CREATE TABLE IF NOT EXISTS infinia_blocks (blocker VARCHAR(24) NOT NULL, blocked VARCHAR(24) NOT NULL," +
                " PRIMARY KEY (blocker, blocked))$t",
            "CREATE TABLE IF NOT EXISTS infinia_stories (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, user VARCHAR(24) NOT NULL," +
                " photo INT NOT NULL, created_at INT NOT NULL DEFAULT 0, KEY idx_user (user, created_at))$t",
            "CREATE TABLE IF NOT EXISTS infinia_story_views (story_id INT UNSIGNED NOT NULL, viewer VARCHAR(24) NOT NULL," +
                " PRIMARY KEY (story_id, viewer))$t",
            "CREATE TABLE IF NOT EXISTS infinia_messages (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, sender VARCHAR(24) NOT NULL," +
                " receiver VARCHAR(24) NOT NULL, text VARCHAR(600) NOT NULL, created_at INT NOT NULL DEFAULT 0, seen TINYINT NOT NULL DEFAULT 0," +
                " KEY idx_recv (receiver, seen), KEY idx_pair (sender, receiver))$t",
            "CREATE TABLE IF NOT EXISTS infinia_reports (id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, reporter VARCHAR(24) NOT NULL," +
                " kind VARCHAR(16) NOT NULL, target VARCHAR(24) NOT NULL, reason VARCHAR(255) NOT NULL, created_at INT NOT NULL DEFAULT 0," +
                " done TINYINT NOT NULL DEFAULT 0, KEY idx_done (done))$t",
        )
        c.createStatement().use { st -> for (s in stmts) try { st.execute(s) } catch (_: Exception) {} }
    }

    // ------------------------------------------------------------------ identity

    /** token|name -> verified character name (as stored) */
    private val verified = ConcurrentHashMap<String, String>()
    @Volatile private var schemaChecked = false

    private fun me(c: Connection, token: String, asName: String): String {
        if (token.isEmpty() || asName.isEmpty()) throw Fail("Start the game from the launcher to use Infinia")
        verified["$token|$asName"]?.let { return it }
        val owner = try { EndlessDirectDb.ownerId(c, token) } catch (e: EndlessApi.ApiException) { throw Fail("Please sign in again in the launcher") }
        val name = one(c, "SELECT name FROM endless_characters WHERE name=? AND owner_id=? LIMIT 1", asName, owner)
            ?.get("name") as? String ?: throw Fail("This character is not on your account")
        verified["$token|$asName"] = name
        return name
    }

    private fun isAdmin(c: Connection, user: String): Boolean {
        val row = EndlessDirectDb.gameRow(c, user) ?: return false
        return (EndlessDirectDb.pickLong(row, "padmin", "admin", "padminlevel") ?: 0L) > 0L
    }

    // ------------------------------------------------------------------ entry point

    /** Runs one Infinia action. Returns JSONObject / JSONArray / Number / null (same as the web API "data"). */
    fun call(action: String, token: String, asName: String, p: Map<String, Any?>): Any? =
        EndlessDirectDb.pooled { c ->
            if (!schemaChecked) { ensureSchema(c); schemaChecked = true }
            val me = me(c, token, asName)
            val now = EndlessDirectDb.now()
            fun str(k: String) = (p[k] as? String ?: p[k]?.toString() ?: "").trim()
            fun int(k: String) = when (val v = p[k]) { is Number -> v.toInt(); is String -> v.toIntOrNull() ?: 0; else -> 0 }

            when (action) {
                "me" -> {
                    val prof = profileRow(c, me)
                    JSONObject().put("user", me).put("display", prof.first).put("bio", prof.second).put("avatar", prof.third)
                        .put("unread", count(c, "SELECT COUNT(*) FROM infinia_messages WHERE receiver=? AND seen=0", me))
                        .put("admin", isAdmin(c, me))
                }

                // ---------------- posts
                "feed" -> {
                    val before = int("before")
                    posts(c, me, "WHERE (p.user=? OR p.user IN (SELECT followee FROM infinia_follows WHERE follower=?))" +
                        (if (before > 0) " AND p.id<?" else "") + " ORDER BY p.id DESC LIMIT 12",
                        *(if (before > 0) arrayOf<Any?>(me, me, before) else arrayOf<Any?>(me, me)))
                }
                "explore" -> {
                    val arr = JSONArray()
                    rows(c, "SELECT id, photo FROM infinia_posts WHERE user NOT IN (SELECT blocked FROM infinia_blocks WHERE blocker=?)" +
                        " AND user NOT IN (SELECT blocker FROM infinia_blocks WHERE blocked=?) ORDER BY id DESC LIMIT 30", me, me)
                        .forEach { arr.put(JSONObject().put("id", it["id"]).put("photo", it["photo"])) }
                    arr
                }
                "post" -> {
                    val arr = posts(c, me, "WHERE p.id=? LIMIT 1", int("id"))
                    if (arr.length() == 0) throw Fail("This post was deleted")
                    arr.getJSONObject(0)
                }
                "create_post" -> {
                    val photo = int("photo")
                    ownPhoto(c, me, photo)
                    exec(c, "INSERT INTO infinia_posts (user, photo, caption, created_at) VALUES (?,?,?,?)", me, photo, str("caption").take(600), now)
                    null
                }
                "delete_post" -> {
                    val id = int("id")
                    val owner = one(c, "SELECT user FROM infinia_posts WHERE id=?", id)?.get("user") as? String ?: return@pooled null
                    if (!owner.equals(me, true) && !isAdmin(c, me)) throw Fail("You can't delete this post")
                    exec(c, "DELETE FROM infinia_posts WHERE id=?", id)
                    exec(c, "DELETE FROM infinia_likes WHERE post_id=?", id)
                    exec(c, "DELETE FROM infinia_comments WHERE post_id=?", id)
                    null
                }
                "like" -> { exec(c, "INSERT IGNORE INTO infinia_likes (post_id, user, created_at) VALUES (?,?,?)", int("id"), me, now); null }
                "unlike" -> { exec(c, "DELETE FROM infinia_likes WHERE post_id=? AND user=?", int("id"), me); null }

                // ---------------- comments
                "comments" -> {
                    val arr = JSONArray()
                    rows(c, "SELECT c.id, c.user, c.text, c.created_at, COALESCE(pr.avatar,0) AS avatar FROM infinia_comments c" +
                        " LEFT JOIN infinia_profiles pr ON pr.user=c.user WHERE c.post_id=? ORDER BY c.id LIMIT 200", int("id"))
                        .forEach { arr.put(JSONObject().put("id", it["id"]).put("user", it["user"]).put("text", it["text"])
                            .put("avatar", it["avatar"]).put("t", it["created_at"])) }
                    arr
                }
                "comment" -> {
                    val text = str("text").take(400)
                    if (text.isEmpty()) throw Fail("Write something first")
                    if (one(c, "SELECT id FROM infinia_posts WHERE id=?", int("id")) == null) throw Fail("This post was deleted")
                    exec(c, "INSERT INTO infinia_comments (post_id, user, text, created_at) VALUES (?,?,?,?)", int("id"), me, text, now)
                    null
                }
                "delete_comment" -> {
                    val row = one(c, "SELECT c.user, p.user AS owner FROM infinia_comments c LEFT JOIN infinia_posts p ON p.id=c.post_id" +
                        " WHERE c.id=?", int("id")) ?: return@pooled null
                    val ok = (row["user"] as? String).equals(me, true) || (row["owner"] as? String).equals(me, true) || isAdmin(c, me)
                    if (!ok) throw Fail("You can't delete this comment")
                    exec(c, "DELETE FROM infinia_comments WHERE id=?", int("id"))
                    null
                }

                // ---------------- people
                "profile" -> profile(c, me, str("user"), now)
                "search" -> {
                    val q = str("q").replace("%", "").replace("_", "\\_")
                    users(c, "SELECT ch.name AS user FROM endless_characters ch WHERE ch.name LIKE ? AND ch.name NOT IN" +
                        " (SELECT blocker FROM infinia_blocks WHERE blocked=?) ORDER BY ch.name LIMIT 25", "%$q%", me)
                }
                "followers" -> users(c, "SELECT follower AS user FROM infinia_follows WHERE followee=? ORDER BY created_at DESC LIMIT 200", str("user"))
                "following" -> users(c, "SELECT followee AS user FROM infinia_follows WHERE follower=? ORDER BY created_at DESC LIMIT 200", str("user"))
                "follow" -> {
                    val u = existing(c, str("user"))
                    if (u.equals(me, true)) throw Fail("You can't follow yourself")
                    if (blockedEither(c, me, u)) throw Fail("You can't follow this account")
                    exec(c, "INSERT IGNORE INTO infinia_follows (follower, followee, created_at) VALUES (?,?,?)", me, u, now); null
                }
                "unfollow" -> { exec(c, "DELETE FROM infinia_follows WHERE follower=? AND followee=?", me, str("user")); null }
                "block" -> {
                    val u = existing(c, str("user"))
                    exec(c, "INSERT IGNORE INTO infinia_blocks (blocker, blocked) VALUES (?,?)", me, u)
                    exec(c, "DELETE FROM infinia_follows WHERE (follower=? AND followee=?) OR (follower=? AND followee=?)", me, u, u, me)
                    null
                }
                "unblock" -> { exec(c, "DELETE FROM infinia_blocks WHERE blocker=? AND blocked=?", me, str("user")); null }
                "edit_profile" -> {
                    val avatar = if (p.containsKey("avatar")) int("avatar").also { if (it > 0) ownPhoto(c, me, it) } else profileRow(c, me).third
                    exec(c, "INSERT INTO infinia_profiles (user, display, bio, avatar, updated_at) VALUES (?,?,?,?,?)" +
                        " ON DUPLICATE KEY UPDATE display=VALUES(display), bio=VALUES(bio), avatar=VALUES(avatar), updated_at=VALUES(updated_at)",
                        me, str("display").take(40), str("bio").take(200), avatar, now)
                    null
                }
                "admin_clear_profile" -> {
                    if (!isAdmin(c, me)) throw Fail("Admins only")
                    exec(c, "UPDATE infinia_profiles SET display='', bio='', avatar=0 WHERE user=?", str("user")); null
                }

                // ---------------- stories (24 h)
                "stories" -> {
                    val arr = JSONArray()
                    rows(c, "SELECT s.user, MAX(s.id) AS last, COALESCE(pr.avatar,0) AS avatar," +
                        " SUM(CASE WHEN v.viewer IS NULL THEN 1 ELSE 0 END) AS unseen FROM infinia_stories s" +
                        " LEFT JOIN infinia_story_views v ON v.story_id=s.id AND v.viewer=?" +
                        " LEFT JOIN infinia_profiles pr ON pr.user=s.user" +
                        " WHERE s.created_at>? AND (s.user=? OR s.user IN (SELECT followee FROM infinia_follows WHERE follower=?))" +
                        " GROUP BY s.user, pr.avatar ORDER BY (s.user=?) DESC, (SUM(CASE WHEN v.viewer IS NULL THEN 1 ELSE 0 END)=0), MAX(s.id) DESC LIMIT 40",
                        me, now - DAY, me, me, me)
                        .forEach { arr.put(JSONObject().put("user", it["user"]).put("avatar", it["avatar"])
                            .put("seen", (it["user"] as? String).equals(me, true) || toLong(it["unseen"]) == 0L)) }
                    arr
                }
                "story_list" -> {
                    val u = str("user")
                    if (blockedEither(c, me, u)) return@pooled JSONArray()
                    val arr = JSONArray()
                    rows(c, "SELECT s.id, s.photo, s.created_at, (SELECT COUNT(*) FROM infinia_story_views v WHERE v.story_id=s.id) AS views" +
                        " FROM infinia_stories s WHERE s.user=? AND s.created_at>? ORDER BY s.id", u, now - DAY)
                        .forEach { arr.put(JSONObject().put("id", it["id"]).put("photo", it["photo"]).put("t", it["created_at"]).put("views", it["views"])) }
                    arr
                }
                "post_story" -> {
                    val photo = int("photo"); ownPhoto(c, me, photo)
                    exec(c, "INSERT INTO infinia_stories (user, photo, created_at) VALUES (?,?,?)", me, photo, now); null
                }
                "view_story" -> { exec(c, "INSERT IGNORE INTO infinia_story_views (story_id, viewer) VALUES (?,?)", int("id"), me); null }
                "delete_story" -> { exec(c, "DELETE FROM infinia_stories WHERE id=? AND user=?", int("id"), me); null }

                // ---------------- direct messages
                "send_message" -> {
                    val u = existing(c, str("user"))
                    val text = str("text").take(600)
                    if (text.isEmpty()) throw Fail("Write something first")
                    if (u.equals(me, true)) throw Fail("You can't message yourself")
                    if (blockedEither(c, me, u)) throw Fail("You can't message this account")
                    exec(c, "INSERT INTO infinia_messages (sender, receiver, text, created_at, seen) VALUES (?,?,?,?,0)", me, u, text, now)
                    null
                }
                "chat" -> {
                    val u = str("user"); val after = int("after")
                    val arr = JSONArray()
                    rows(c, "SELECT id, sender, text, created_at FROM infinia_messages WHERE id>? AND" +
                        " ((sender=? AND receiver=?) OR (sender=? AND receiver=?)) ORDER BY id DESC LIMIT 100", after, me, u, u, me)
                        .asReversed().forEach { arr.put(JSONObject().put("id", it["id"]).put("text", it["text"])
                            .put("mine", (it["sender"] as? String).equals(me, true)).put("t", it["created_at"])) }
                    exec(c, "UPDATE infinia_messages SET seen=1 WHERE receiver=? AND sender=? AND seen=0", me, u)
                    arr
                }
                "inbox" -> {
                    val arr = JSONArray()
                    rows(c, "SELECT m.* , COALESCE(pr.avatar,0) AS avatar FROM (" +
                        " SELECT IF(sender=?, receiver, sender) AS other, MAX(id) AS last_id," +
                        " SUM(CASE WHEN receiver=? AND seen=0 THEN 1 ELSE 0 END) AS unread" +
                        " FROM infinia_messages WHERE sender=? OR receiver=? GROUP BY other) m" +
                        " LEFT JOIN infinia_profiles pr ON pr.user=m.other ORDER BY m.last_id DESC LIMIT 50", me, me, me, me)
                        .forEach { r ->
                            val last = one(c, "SELECT sender, text, created_at FROM infinia_messages WHERE id=?", r["last_id"])
                            arr.put(JSONObject().put("user", r["other"]).put("avatar", r["avatar"]).put("unread", toLong(r["unread"]))
                                .put("last", last?.get("text") ?: "").put("t", last?.get("created_at") ?: 0)
                                .put("mine", (last?.get("sender") as? String).equals(me, true)))
                        }
                    arr
                }

                // ---------------- activity
                "activity" -> {
                    val arr = JSONArray()
                    rows(c, "SELECT * FROM (" +
                        " SELECT 'like' AS k, l.user, '' AS text, p.id AS post, p.photo, l.created_at AS t FROM infinia_likes l" +
                        "  JOIN infinia_posts p ON p.id=l.post_id WHERE p.user=? AND l.user<>?" +
                        " UNION ALL SELECT 'comment', c.user, c.text, p.id, p.photo, c.created_at FROM infinia_comments c" +
                        "  JOIN infinia_posts p ON p.id=c.post_id WHERE p.user=? AND c.user<>?" +
                        " UNION ALL SELECT 'follow', f.follower, '', 0, 0, f.created_at FROM infinia_follows f WHERE f.followee=?" +
                        ") a ORDER BY t DESC LIMIT 50", me, me, me, me, me)
                        .forEach { r ->
                            arr.put(JSONObject().put("k", r["k"]).put("user", r["user"]).put("text", r["text"])
                                .put("post", r["post"]).put("photo", r["photo"]).put("t", r["t"])
                                .put("avatar", profileRow(c, r["user"] as? String ?: "").third))
                        }
                    arr
                }

                // ---------------- reports
                "report" -> {
                    exec(c, "INSERT INTO infinia_reports (reporter, kind, target, reason, created_at, done) VALUES (?,?,?,?,?,0)",
                        me, str("kind").take(16), str("target").take(24), str("reason").take(255), now); null
                }
                "reports" -> {
                    if (!isAdmin(c, me)) throw Fail("Admins only")
                    val arr = JSONArray()
                    rows(c, "SELECT * FROM infinia_reports WHERE done=0 ORDER BY id DESC LIMIT 100")
                        .forEach { arr.put(JSONObject().put("id", it["id"]).put("kind", it["kind"]).put("target", it["target"])
                            .put("reason", it["reason"]).put("reporter", it["reporter"]).put("t", it["created_at"])) }
                    arr
                }
                "report_done" -> {
                    if (!isAdmin(c, me)) throw Fail("Admins only")
                    exec(c, "UPDATE infinia_reports SET done=1 WHERE id=?", int("id")); null
                }

                // ---------------- photos
                "upload_photo" -> {
                    val bytes = try { Base64.decode(str("jpeg"), Base64.DEFAULT) } catch (e: Exception) { ByteArray(0) }
                    if (bytes.size < 100) throw Fail("Could not read the photo")
                    if (bytes.size > 3 * 1024 * 1024) throw Fail("The photo is too large")
                    if (count(c, "SELECT COUNT(*) FROM infinia_photos WHERE owner=? AND created_at>?", me, now - 3600) >= 40)
                        throw Fail("Too many photos. Try again later")
                    c.prepareStatement("INSERT INTO infinia_photos (owner, data, created_at) VALUES (?,?,?)",
                        java.sql.Statement.RETURN_GENERATED_KEYS).use { ps ->
                        ps.setString(1, me); ps.setBytes(2, bytes); ps.setInt(3, now)
                        ps.executeUpdate()
                        ps.generatedKeys.use { if (it.next()) it.getInt(1) else throw Fail("Upload failed") }
                    }
                }

                else -> throw Fail("This feature is not available")
            }
        }

    /** JPEG bytes of picture [id] (null = missing) */
    fun photo(id: Int): ByteArray? = EndlessDirectDb.pooled { c ->
        c.prepareStatement("SELECT data FROM infinia_photos WHERE id=?").use { ps ->
            ps.setInt(1, id)
            ps.executeQuery().use { if (it.next()) it.getBytes(1) else null }
        }
    }

    // ------------------------------------------------------------------ building blocks

    private fun posts(c: Connection, me: String, where: String, vararg args: Any?): JSONArray {
        val arr = JSONArray()
        val sql = "SELECT p.id, p.user, p.photo, p.caption, p.created_at, COALESCE(pr.avatar,0) AS avatar," +
            " (SELECT COUNT(*) FROM infinia_likes l WHERE l.post_id=p.id) AS likes," +
            " (SELECT COUNT(*) FROM infinia_likes l WHERE l.post_id=p.id AND l.user=?) AS liked," +
            " (SELECT COUNT(*) FROM infinia_comments cm WHERE cm.post_id=p.id) AS comments" +
            " FROM infinia_posts p LEFT JOIN infinia_profiles pr ON pr.user=p.user " +
            where.replaceFirst("WHERE ", "WHERE p.user NOT IN (SELECT blocked FROM infinia_blocks WHERE blocker=?) AND " +
                "p.user NOT IN (SELECT blocker FROM infinia_blocks WHERE blocked=?) AND ")
        rows(c, sql, me, me, me, *args).forEach {
            arr.put(JSONObject().put("id", it["id"]).put("user", it["user"]).put("photo", it["photo"])
                .put("caption", it["caption"]).put("t", it["created_at"]).put("avatar", it["avatar"])
                .put("likes", toLong(it["likes"])).put("liked", toLong(it["liked"]) > 0).put("comments", toLong(it["comments"])))
        }
        return arr
    }

    private fun profile(c: Connection, me: String, userIn: String, now: Int): JSONObject {
        val user = existing(c, userIn)
        if (!user.equals(me, true) && one(c, "SELECT 1 AS x FROM infinia_blocks WHERE blocker=? AND blocked=?", user, me) != null)
            throw Fail("User not found")
        val prof = profileRow(c, user)
        val grid = JSONArray()
        rows(c, "SELECT id, photo FROM infinia_posts WHERE user=? ORDER BY id DESC LIMIT 60", user)
            .forEach { grid.put(JSONObject().put("id", it["id"]).put("photo", it["photo"])) }
        return JSONObject().put("user", user).put("display", prof.first).put("bio", prof.second).put("avatar", prof.third)
            .put("posts", count(c, "SELECT COUNT(*) FROM infinia_posts WHERE user=?", user))
            .put("followers", count(c, "SELECT COUNT(*) FROM infinia_follows WHERE followee=?", user))
            .put("following", count(c, "SELECT COUNT(*) FROM infinia_follows WHERE follower=?", user))
            .put("i_follow", one(c, "SELECT 1 AS x FROM infinia_follows WHERE follower=? AND followee=?", me, user) != null)
            .put("follows_me", one(c, "SELECT 1 AS x FROM infinia_follows WHERE follower=? AND followee=?", user, me) != null)
            .put("i_blocked", one(c, "SELECT 1 AS x FROM infinia_blocks WHERE blocker=? AND blocked=?", me, user) != null)
            .put("has_story", count(c, "SELECT COUNT(*) FROM infinia_stories WHERE user=? AND created_at>?", user, now - DAY) > 0)
            .put("grid", grid)
    }

    /** list of people: [{user, display, avatar}] from a query that returns a "user" column */
    private fun users(c: Connection, sql: String, vararg args: Any?): JSONArray {
        val arr = JSONArray()
        rows(c, sql, *args).forEach { r ->
            val u = r["user"] as? String ?: return@forEach
            val prof = profileRow(c, u)
            arr.put(JSONObject().put("user", u).put("display", prof.first).put("avatar", prof.third))
        }
        return arr
    }

    /** display name (default "Name Surname"), bio, avatar photo id */
    private fun profileRow(c: Connection, user: String): Triple<String, String, Int> {
        val r = one(c, "SELECT display, bio, avatar FROM infinia_profiles WHERE user=?", user)
        val display = (r?.get("display") as? String)?.takeIf { it.isNotBlank() } ?: user.replace('_', ' ')
        return Triple(display, r?.get("bio") as? String ?: "", toLong(r?.get("avatar")).toInt())
    }

    /** the name as stored, or an error if there is no such character */
    private fun existing(c: Connection, user: String): String =
        one(c, "SELECT name FROM endless_characters WHERE name=? LIMIT 1", user)?.get("name") as? String
            ?: throw Fail("User not found")

    private fun blockedEither(c: Connection, a: String, b: String) =
        one(c, "SELECT 1 AS x FROM infinia_blocks WHERE (blocker=? AND blocked=?) OR (blocker=? AND blocked=?)", a, b, b, a) != null

    private fun ownPhoto(c: Connection, me: String, id: Int) {
        val owner = one(c, "SELECT owner FROM infinia_photos WHERE id=?", id)?.get("owner") as? String
        if (owner == null || !owner.equals(me, true)) throw Fail("Photo not found, please upload it again")
    }

    // ------------------------------------------------------------------ JDBC helpers

    private fun bind(ps: PreparedStatement, args: Array<out Any?>) {
        args.forEachIndexed { i, a ->
            when (a) {
                null -> ps.setNull(i + 1, java.sql.Types.VARCHAR)
                is Int -> ps.setInt(i + 1, a)
                is Long -> ps.setLong(i + 1, a)
                is Number -> ps.setLong(i + 1, a.toLong())
                is Boolean -> ps.setInt(i + 1, if (a) 1 else 0)
                else -> ps.setString(i + 1, a.toString())
            }
        }
    }

    private fun rows(c: Connection, sql: String, vararg args: Any?): List<Map<String, Any?>> =
        c.prepareStatement(sql).use { ps ->
            bind(ps, args)
            ps.executeQuery().use { rs -> val out = ArrayList<Map<String, Any?>>(); while (rs.next()) out.add(row(rs)); out }
        }

    private fun one(c: Connection, sql: String, vararg args: Any?): Map<String, Any?>? = rows(c, sql, *args).firstOrNull()

    private fun count(c: Connection, sql: String, vararg args: Any?): Long =
        c.prepareStatement(sql).use { ps -> bind(ps, args); ps.executeQuery().use { if (it.next()) it.getLong(1) else 0L } }

    private fun exec(c: Connection, sql: String, vararg args: Any?): Int =
        c.prepareStatement(sql).use { ps -> bind(ps, args); ps.executeUpdate() }

    private fun row(rs: ResultSet): Map<String, Any?> {
        val md = rs.metaData
        val m = HashMap<String, Any?>(md.columnCount * 2)
        for (i in 1..md.columnCount) {
            val v = rs.getObject(i)
            m[md.getColumnLabel(i)] = when (v) {
                is java.math.BigDecimal -> v.toLong()
                is java.math.BigInteger -> v.toLong()
                is ByteArray -> null
                else -> v
            }
        }
        return m
    }

    private fun toLong(v: Any?): Long = when (v) { is Number -> v.toLong(); is String -> v.toLongOrNull() ?: 0L; else -> 0L }
}
