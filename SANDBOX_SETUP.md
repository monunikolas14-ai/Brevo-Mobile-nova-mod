# ENDLESS launcher — altare Bangkok sandbox (November 2026)

## Already set in this project
| Setting | Value | File |
|---|---|---|
| Game server | `185.207.8.45 : 25130` (UDP) | `EndlessConfig.kt` → `SERVERS`, native default in `cpp/multiplayer/main.cpp` |
| Launcher → database | HTTPS API `server/endless-api` (MySQL on 127.0.0.1, no bore tunnel) | `endless.properties` → `apiUrl`; API `.env` |
| MySQL password | only in the API `.env` and `force.pwn` (rotate the old one – it was in APKs) | `server/endless-api/.env` |
| Client messages | readable English instead of `пїЅпїЅ…` (wrong password, server full, rejected, restarting) | `net/netgame.cpp`, `net/netrpc.cpp` |

## force.pwn (gamemode) changes
- `MYSQL_PASS` = new sandbox password (`MYSQL_HOST` stays `127.0.0.1`, same sandbox).
- No more "This character belongs to an ENDLESS account" kick after an automatic reconnect:
  the launch ticket lasts 5 minutes after joining and is renewed for 5 minutes when a player times out.
- About 100 destroyed Russian text pieces (shown as garbage in chat / dialogs) removed.
- The advertising filter (`IsIpFound`) no longer treats every message as an ad after that cleanup.
Compile it with pawncc on a PC and upload `gamemodes/force.amx` (or your gamemode name) in the panel → Files.

## When something changes
- **bore tunnel**: no longer used by the launcher. The API connects to MySQL locally (see ENDLESS_API_MIGRATION.md).
- **New sandbox / new IP or port**: update `SERVERS` (and the default in `main.cpp`).
- **MySQL password changed**: update `DB_PASS` in `server/endless-api/.env` and `MYSQL_PASS` in force.pwn (no APK rebuild).

## Build
Set `apiUrl` in `endless.properties` first (a release build refuses to start without it), then
Android Studio → Build → Build APK(s) (or `gradlew assembleVer_releaseRelease`). Install over the old app.

## Ping and disconnects — what decides them
- Ping = distance + mobile network. Bangkok is close to India; nothing in the APK can lower it further.
- The panel (v2) no longer uses cpulimit, which paused the server and caused lag / "connection lost".
- A phone that loses signal or locks the screen for ~10 s still drops; the client then reconnects by itself,
  and with the force.pwn fix above it is let back in.

## Deep-scan fixes in force.pwn (round 2)
- Removed `SetTimer("Lights", 300, true)`: there is no `Lights()` function, the timer fired 3x per second for nothing.
- `/aleaders` showed nothing: the query called a callback named `Leaders`, the function is `aLeaders`.
- Election candidate input wrote 35 characters into a 32-character array (memory overwrite) → `s[32]`.
- Admin prefixes used an invalid sscanf size `s[16+1]` → plain `format()`.
- Bank log read the IP (up to 32 chars) into a 24-character field → limited to 24.
Checked and OK: every other timer / MySQL callback exists; per-player fast timers are killed on disconnect;
no ping-based kicks; OnPlayerUpdate is light.

## Performance round (force.pwn + server.cfg)
- profiler plugin disabled in the script (it slowed every function call). Remove `profiler.so` from `plugins` in server.cfg.
- `Streamer_TickRate(25)`: objects / pickups / labels appear sooner while moving.
- Recommended server.cfg (panel → Settings): `stream_rate 500`, `stream_distance 300.0`, `sleep 2`, `lagcompmode 1`,
  keep `onfoot_rate 40`, `incar_rate 40`, `weapon_rate 40` (lower values make phones upload more and lag on mobile data).

## New spawn selection screen
Files: `res/layout/choosespawn.xml`, `res/layout/spawn_card.xml`, `java/com/enrp/game/gui/ChooseSpawn.kt`,
`res/drawable/spawn_*.xml`, `res/drawable/ic_spawn_*.xml`.
- The live game camera shows through a dark shade (no stock background picture).
- Five colour cards (organization blue, station orange, last position purple, garage teal, house green),
  white line icons, numbers, lock on places the player does not have.
- Animations: cards slide up one after another, the chosen card grows with a red ring, the SPAWN button
  pulses and names the chosen place; tapping a locked place shakes it.
- Real photos: put your own in-game screenshots in `res/drawable-nodpi/` named
  `spawn_photo_1.jpg` (organization), `spawn_photo_2.jpg` (station), `spawn_photo_3.jpg` (last position),
  `spawn_photo_4.jpg` (garage), `spawn_photo_5.jpg` (house) — portrait, about 600 x 800 px, under 200 KB.
  The card then shows the photo with a light colour wash. Without a photo it shows the colour gradient.
- The server side is unchanged (same ids 1-5, same packet).
