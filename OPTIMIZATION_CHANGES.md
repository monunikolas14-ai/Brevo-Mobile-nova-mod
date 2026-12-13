# ENDLESS launcher – optimisation & security pass (November 2026)

Package name `com.endless.launcher`, namespace `com.enrp.game`, signing config, native code (C++/JNI), game assets,
database schema and the gamemode are **unchanged**. No feature was removed.

## Root causes found
| Symptom | Cause | Fix |
|---|---|---|
| Game freezes ~8 s after "Loading Map" | `Samp.hideLoadingScreen()` (called from the native render thread) blocked up to 8 s on `EndlessApi.play()` | skipped while the ticket is < 150 s old (normal case); otherwise one call, max 4 s |
| PLAY slow | `play()` first tried 3 public-IP services **one after another**, 7 s timeout each – but `force.pwn` only *logs* `launch_ip` | no IP lookups on the PLAY path; the API records the caller's address |
| PLAY slow (2) | ticket written only after the full file scan; `missingGameFiles()` (stats every cache file) ran **twice** | ticket requested in parallel with the scan; second scan removed |
| DB / login / characters slow | every call opened a **new MySQL connection through bore.pub** (TCP + MySQL handshake + auth); first call also ran ~25 DDL statements from the phone | HTTPS API with a server-side MySQL pool; phone keeps one HTTPS connection alive (OkHttp pool) |
| Timeouts / tunnel failures | public TCP tunnel to MySQL, port changes on restart | tunnel no longer used by the launcher |
| Duplicate requests | Home loaded server status in `build()` *and* `onResume()`; characters reloaded right after create/delete; reports + characters loaded sequentially | caches + single-flight de-duplication; local cache updates; parallel loads |
| Character screen waits | list only requested when the screen opens | prefetched on Home; cached list drawn at once, refreshed behind it |
| Spawn screen waits | options requested when the screen opens | prefetched when a character is selected |
| Double taps | PLAY / card could open a screen twice | `EndlessActivity.go()` 700 ms guard; `play()` guard |

## Security
- DB password and host removed from the source; release APKs contain **no DB login and no MySQL driver**
  (`debugImplementation` only). **Rotate the old password** – it shipped in earlier APKs (see `ENDLESS_API_MIGRATION.md`).
- Passwords: salted PBKDF2-SHA256 (100k – the Cloudflare Workers maximum) instead of unsalted SHA-256; old hashes accepted and upgraded at login.
- Tokens stored hashed (SHA-256) in `endless_users.token` (same column); old raw tokens migrate on first use.
- Server-side validation of everything the phone sends (names, skins, age, origin, spawn, ownership, limits).
- Login / register / request rate limits; body size limits; Infinia uploads must be JPEG.
- Logout now also invalidates the token on the server.
- Release build refuses a non-`https://` API address.

## Modified / added files
**Android – modified**
- `app/build.gradle` – BuildConfig fields from `endless.properties` / `endless-db.properties`; release guard;
  MySQL driver → `debugImplementation`; explicit `kotlinx-coroutines-android`
- `app/src/main/java/com/enrp/launcher/endless/EndlessConfig.kt` – credentials removed; values from BuildConfig
- `.../endless/EndlessApi.kt` – caches, single-flight, prefetch, no blocking IP lookups, ticket tracking, all ops via API
- `.../endless/EndlessHttpApi.kt` – shared pooled client, retries for safe calls, + delete/report/age/origin/logout
- `.../endless/EndlessDirectDb.kt` – (debug only) pooled for every call, cheaper borrow, PBKDF2 + hashed tokens,
  server-side validation, transaction on create
- `.../endless/Session.kt` – ticket timestamp; logout invalidates server token
- `.../ui/ServerStatus.kt` – 15 s cache, shared in-flight check, `cached()`, UDP timeout 1.5 s
- `.../ui/EndlessActivity.kt` – double-tap guard in `go()`
- `.../activities/HomeActivity.kt` – no duplicate status load, instant cached status, character prefetch
- `.../activities/CharacterActivity.kt` – cached list first, one load at a time, no reload after create/delete, spawn prefetch, double-tap guard
- `.../activities/LoadGameActivity.kt` – ticket in parallel with file check, single file scan, ticket time saved
- `.../activities/ReportsActivity.kt` – parallel loads
- `app/src/main/java/com/enrp/game/core/Samp.kt` – non-blocking launch-window refresh (JNI method unchanged)
- `app/src/main/java/com/enrp/game/gui/endless/InfiniaApi.kt` – shared pooled client (+ retries for read-only actions)

**Android – added**
- `.../endless/EndlessHttp.kt` – the single OkHttp client (pool, timeouts, error mapping)
- `endless.properties` – `apiUrl` (set this!), `endless-db.properties.example`, `.gitignore`

**Backend – added** `server/endless-api/` (Node.js): `src/{server,launcher,infinia,auth,schema,db,config,ratelimit,errors}.js`,
`test/api.test.js`, `package.json`, `.env.example`, `README.md`

**Docs** – added `ENDLESS_API_MIGRATION.md`, this file; updated `README.md`, `ENDLESS_SETUP.md`, `SANDBOX_SETUP.md`,
`DIRECT_DB_SETUP.txt` (leaked password removed, marked outdated).

**Not changed:** all C++/JNI/native code, `CMakeLists.txt`, manifest, layouts, resources, assets, `endless_schema.sql`,
`force.pwn` (it still contains `MYSQL_PASS` – it runs on the server; update it when you rotate the password).

## Build
1. Deploy the API and set `apiUrl` in `endless.properties` (`ENDLESS_API_MIGRATION.md`).
2. Android Studio (Ladybug+), JDK 17+, NDK `28.0.13004108` → open the project → Sync.
3. Test APK: `gradlew assembleVer_releaseDebug` (or Build → Build APK(s)).
4. Release APK (arm64): `gradlew assembleVer_releaseRelease` · 32+64-bit: add `-PallAbi` · Play bundle: `gradlew bundleVer_releaseRelease -PallAbi`.
   Output: `app/build/outputs/apk/ver_release/release/enrp-release.apk`.

## What was verified – and what was not
- ✅ Backend: `npm test` – 8 tests pass (auth/hash upgrade, token migration, full register→login→create→play→spawn→
  delete flow, limits, HTTP routing/gzip/413/photo caching). Run against a **fake** DB, not real MySQL.
- ✅ PBKDF2 format produced by the JDK `PBKDF2WithHmacSHA256` (same API as Android) matches Node byte-for-byte.
- ✅ All 144 Kotlin files: bracket/paren/brace structure check; every changed call site reviewed by hand.
- ❌ **Not compiled**: the environment used had no Android SDK, Gradle, Kotlin compiler or internet. The first real
  Gradle build must be done in Android Studio. No APK was built.
- ❌ Infinia SQL was ported 1:1 but not executed against MySQL.

## Left as-is on purpose (noted for later)
- `android:usesCleartextTraffic="true"` stays: in-game radio streams are often `http://`. API calls are forced to HTTPS in code.
- Lobby music still uses `MediaPlayer.create` on the main thread (tens of ms; changing it risks the loop/fade logic).
- `Emoji` decodes cached emoji files inside `draw()` when not in memory (online mode only).
- Infinia photos (`/infinia/img/<id>`) are public by id, like the old worker.

## Update – Cloudflare Workers + Hyperdrive hosting
- `server/endless-api` can now also run as a **Cloudflare Worker** (`worker/`, `wrangler.jsonc`, `HYPERDRIVE_SETUP.md`),
  reaching MySQL through Hyperdrive + Workers VPC + a `cloudflared` tunnel (no public MySQL port, no bore).
  It replaces `endless-api-worker.zip`: same code as the Node server, all actions incl. delete/reports/logout/Infinia,
  no per-request `CREATE TABLE`, Rate Limiting bindings, edge-cached Infinia photos, smart placement.
- **Password hashing changed from 210,000 to 100,000 PBKDF2 rounds** in `src/auth.js` and `EndlessDirectDb.kt`:
  Cloudflare Workers refuse more than 100,000 on every plan, and one shared format keeps every host compatible.
  `auth.js` now uses Web Crypto (works on Node and Workers) and also reads the first worker's `pbkdf2$...` hashes.
- `play` writes `launch_until` with the database clock (`UNIX_TIMESTAMP()`), the same clock force.pwn compares.
- Shared code split so the Worker bundle has no Node-only parts: `src/settings.js`, `src/pool.js`.
- Tests: 17 (10 Node API + 7 Worker handler). The Worker handler was also bundled with esbuild (what wrangler uses)
  and the bundle executed. **Not done here:** a real `wrangler deploy`, Hyperdrive, tunnel or MySQL – no Cloudflare
  account or network in this environment.
