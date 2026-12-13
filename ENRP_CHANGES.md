# ENRP fix pass

## Crash while "Loading Map"
1. `cpp/multiplayer/game/hooks.cpp` – NvFOpen: read past the end of short file names (`r1+12` without a length
   check), unbounded `strcpy`/`sprintf`, no NULL check after `malloc`. All bounds-checked now.
2. `cpp/multiplayer/game/Streaming.cpp` – AddImageToList: `assert("...")` never fired, so a full list wrote past
   `ms_files[]`. Now returns -1 and logs.
3. `LoadGameActivity.kt` – the pre-check before Loading Map only looked for `texdb` / `data` folders, but the map loader
   opened a fixed list TEXDB/GTA3, GTA_INT, SKINS, CARS, SAMP, SAMPCOL.IMG – but this cache has PLAYER.IMG and no SKINS/CARS.IMG = crash. The loader now opens only archives that exist (case-insensitive, real names, PLAYER.IMG supported). The check now
   covers every file the loader opens (case-insensitive), re-downloads the cache once automatically, then shows which
   files are missing instead of crashing. Also refuses to start with < 150 MB free storage.

## No lobby music / no sound
- `res/raw/launcher_music` did not exist → the player had nothing to play. Added `launcher_music.ogg`
  (original track generated for ENRP, no copyright issues).
- Loop window was 87 s – 128 s: with any shorter track it seeked past the end → silence. Loop points that don't fit
  the track are now ignored. Default = loop whole track.
- `LauncherMusic.kt` rewritten: audio focus, error listener that recreates the player, completion safety net,
  `finish()` is thread-safe (it is called from the native thread).
- `ogg/wav` added to `noCompress` (MediaPlayer can't open compressed raw resources).

## GRP → ENRP
- Java/Kotlin package `com.goldrp` → `com.enrp` (all code, layouts, manifest, JNI function names, FindClass strings).
- Namespace `com.enrp.game`, app name `ENRP`, project name `ENRP` (was "GRx64 V3"), APK name `enrp-release.apk`.

## Google Play
- Removed `LoadApkActivity` (downloads & installs APKs itself – violates Play policy).
- `allowBackup=false`. Removed `local.properties` (previous developer's PC path).
- Removed `server/` (index.js etc.) from the launcher project.

## Lobby music: endless_music.mp3 (1:27 – 2:08)
- `res/raw/launcher_music.ogg` replaced with the 1:27 – 2:08 part of `endless_music.mp3` (41 s, Vorbis 44.1 kHz).
- The cut is baked into the file, so `MUSIC_LOOP_START_MS / END_MS` stay 0 / 0 and the whole clip loops (gapless, no seek).

## Build fix
- `LoadGameActivity.kt`: the KDoc contained `TEXDB/*.IMG`. Kotlin nests comments, so `/*` opened a second comment
  and the rest of the file was swallowed (16 compile errors). Written as `TEXDB/<name>.IMG` now.

## Launcher crash audit
- `BaseActivity`: `binding` is no longer set to null in `onDestroy`. Pressing back while characters / spawn points
  were loading made the finished network call touch the binding → "Binding not initialized" crash.
- `CharacterActivity`, `SpawnActivity`, `LoadGameActivity`: a closed screen (CancellationException) is no longer
  handled like a network error.
- `LoadGameActivity.launchGame`: writing settings.ini can fail (full storage) → now an error dialog, not a crash.
  The game is started only while the launcher is visible (going home during "Loading Map" used to close the
  launcher with nothing started).
- `SettingsManager`: write errors caught; endless recursion on an unreadable file removed; defaults written without
  indentation; `setValue` creates a missing `[client]` section (name / ip / port were silently dropped).
- `SystemUtils.openWebPage`: no crash when no browser is installed.
- `ObjectFileDownloader.unbindService`: no "Service not registered" crash.
- 16 very large images (up to 3840×2160) moved from `drawable/` to `drawable-nodpi/`. In `drawable/` Android
  scales them up 3–4× on modern phones (>100 MB bitmap → "Canvas: trying to draw too large bitmap" crash).
  They are currently unused, so nothing looks different.

## Character names / settings.ini (found while checking the MySQL API)
- The name pattern `Name_Surname` allowed 25 characters, SA-MP allows 24. A 25-character name was rejected or cut
  by MySQL (`VARCHAR(24)`) and overflowed the game's 25-byte nickname buffer into the server IP → the game
  could not connect. Now limited to 24 in the launcher, in the API (index.js) and with bounded copies in
  `CSettings.cpp`.
- `CSettings.cpp`: `std::string(NULL)` crash when `name` or `Font` was missing from settings.ini; all `strcpy` → `snprintf`.
- `vendor/ini/config.cpp`: use-after-free when a line was longer than 126 characters (`value` pointed into the old
  buffer after `realloc`), and a write past the buffer on long comment lines.

## Careful check of every game file after download
After the cache zip is downloaded, the launcher now:
1. **Unpacks** every file and checks its size and CRC-32 against the zip while writing. A mismatch = broken
   download → the zip is deleted and PLAY downloads it again. Free space is checked before unpacking.
   Duplicate paths in the zip (also only differing in upper/lower case) are handled like a normal unzip.
2. **Reads every unpacked file back** from the phone storage and checks size + CRC-32 again ("Checking game files %").
3. Files that were not stored correctly are **extracted again and re-checked**. If they are still wrong:
   clear message + full download on the next PLAY.
4. Checks every `.img` archive (VER2): header, entry count and that every entry lies inside the file.
   A broken archive is broken INSIDE cache.zip (it would crash "Loading Map"), so the player gets a clear
   "contact support" message instead of a crash. Switch: `EndlessConfig.BLOCK_DAMAGED_ARCHIVES`.
5. Saves the file list (`.endless_cache_index.txt`). **Before every game start** all game data files
   (.img .dat .ide .ipl .txd .dff .col .scm .ifp .fxp .zon .ttf .cfg, texdb/*.txt) must still exist with the
   right size; otherwise the cache is repaired automatically. Files the game writes itself (settings.ini,
   gta_sa.set, Adjustable.cfg, CINFO/MINFO.BIN) are not checked.
6. An interrupted unpack (app killed, phone off) is detected (`Session.unpackPending`) and done again on the
   next PLAY, reusing the zip if it is still there.
All file checks now run off the main thread.

## Settings button + crash log download (home screen)
**Why the game crash on "Loading Map" could not be diagnosed:** the game already logs every file it opens and has a
crash handler, but `USE_FILE_LOG` was `false` in `cpp/multiplayer/game/common.h`, so nothing was ever written to disk.
On top of that the crash handlers called the previous handler (Android/Crashlytics) FIRST – that one ends the
process, so the crash info was never written even with file logging on.

Native (`cpp/multiplayer/main.cpp`, `game/common.h`):
- `USE_FILE_LOG true` → `<game folder>/log.txt` (every file opened while loading, errors such as
  "NVFOpen hook | Error: file not found") and `crash_log.txt` (signal, last file, last model, registers, backtrace).
- Crash handlers now write the crash info first, then call the previous handler, then restore the default action
  (no endless fault loop). One shared handler for SIGSEGV / SIGABRT / SIGFPE / SIGBUS.
- `Log()` is thread-safe (mutex), has timestamps and a session header, keeps lines logged before the game folder is
  known and writes them later. The old code wrote the file path into the message buffer (first line of every session
  was lost). `CrashLog()` never blocks (trylock) and also copies every crash line into log.txt.
- Very early crashes (before the game folder is known) go to the app's internal folder; the launcher reads both.
- Crash time is printed as `YYYY-MM-DD HH:MM:SS` (was day/0-based month/years since 1900).

Launcher:
- Home screen: **gear button (top right)** → Settings panel (`EndlessSettings.kt`, `endless_dialog_settings.xml`):
  launcher music on/off, last crash summary, **DOWNLOAD LOG**, **SHARE**, **CLEAR**.
- Red dot on the gear when the game crashed and Settings has not been opened since.
- DOWNLOAD LOG saves `Download/ENRP/ENRP_log_<date>.txt` (Android 10+, no permission needed; Android 8–9 opens the
  system "save as" picker). SHARE opens the share sheet (Discord, Telegram, e-mail) through the FileProvider
  (`provider_paths.xml`: `cache-path logs/`).
- `utils/CrashLogger.kt` builds ONE report: device / RAM / free storage, why Android last closed the app
  (`ApplicationExitInfo`, Android 11+: native crash + signal, out of memory, ANR …), game file check (missing / changed
  files, damaged archives, every texdb/*.img and SAMP/ file with size), crash_log.txt, java_crash.txt, log.txt,
  the same files from the session before, and the app's logcat.
- Java/Kotlin crashes (launcher and game UI) are written to `java_crash.txt` (`CrashLogger.install` in
  `BaseActivity` and `Samp`).
- Every PLAY (`LoadGameActivity`) moves the last session's logs to `*_prev.txt`, so the report always shows the
  crashed session plus the one before.

## Crash at game start in CFont::Initialise (SIGSEGV, fault addr 0x110)
- Crash log: `TextureDatabaseRuntime::GetTexture` ← `RwTextureRead` ← `CFont::AddStandardTexture` ←
  `CFont::Initialise` ← `CGame::InitialiseRenderWare`, right after "file not found" for `texdb/skins/skins.txt`
  and `texdb/cars/cars.txt`.
- Cause: `CGame::InitialiseRenderWare` passed the result of `TextureDatabaseRuntime::Load("skins"/"cars")` straight
  to `Register()`. When the database does not exist `Load` returns NULL, so a NULL pointer ended up in the list of
  registered databases. The first texture lookup (the font texture) walks that list → reads `NULL->…` at 0x110.
- Fix: `game.cpp` only registers skins / cars when they loaded (and logs that they were skipped);
  `TextureDatabaseRuntime::Register` ignores NULL as a second safety net.
- Note: the current cache has no `texdb/gui`, `texdb/skins` or `texdb/cars`. The game now starts without them, but
  GUI icons (`LoadTextureFromDB("gui", …)`) will be missing until they are added to cache.zip.

## Character list empty after creating / "start the game from the ENDLESS launcher" kick
- `EndlessHttpApi.characters`: any API answer that was not a plain JSON array (e.g. `{"characters":[...]}`,
  `null`, rows with `Name` instead of `name`) silently became an EMPTY list → three CREATE slots although the
  character existed. Both shapes are read now, bad rows are skipped one by one, unknown answers show an error,
  and the raw answer is logged (`EndlessApi` tag) for debugging.
- `CharacterActivity`: a newly created character is shown at once and kept even if the reload does not return it yet.
- `Samp.refreshLaunchWindow` (called from `hideLoadingScreen`, right before the client connects): opens the
  3-minute auto-login window again. Before, it was opened BEFORE "Loading Map"; on slow phones / first start the map
  took longer than 3 minutes, the window had closed and force.pwn kicked the player with
  "This character belongs to an ENDLESS account".
- Still server-side (not in this project): force.pwn also requires the SAME IP as the launcher. On mobile data
  (Jio / Airtel CGNAT, IPv6) the web request and the game connection often leave from different public IPs → kick.
  Remove or relax the IP comparison in `Endless_OnLaunchCheck` (keep name + launch_until).

## Settings rebuilt (home screen gear button)
`endless/EndlessSettings.kt` – new settings panel (built in code, scales like the sdp layouts; the old
`endless_dialog_settings.xml` was removed). Sidebar with 7 sections:
- **Graphics**: frame-rate limit (30/45/60/90/120/144, only what the screen supports), FPS counter, weapons on the body.
- **Interface**: chat text size, name tag / label size, text outline, 3D texts while driving, health/armour numbers,
  damage indicator.
  Graphics + Interface write `SAMP/settings.ini` with the exact keys `CSettings::LoadSettings` reads (fps, debug, outfit,
  ChatFontSize, FontSize, FontOutline, text3dinveh, hparmourtext, damageinformer) – applied on the next game start.
  Each section has "Reset to default".
- **Audio**: launcher music on/off + volume slider (new `LauncherMusic.volumePercent`, saved, applied at once).
- **Account**: e-mail, current server + Change, password help, Log out (with confirmation).
- **Game files**: status / version, used + free storage, Check game files (repairs on next PLAY), Clear temporary
  files, Download again (with confirmation). Disabled while a background download runs.
- **Support**: last crash + log excerpt, Download / Share / Clear log, community links. Opens automatically after a crash.
- **About**: version + build, device info, Copy support info, Server Rules / Privacy / EULA.
In-panel confirmations and status messages, tap outside or back to close.

## Futuristic launcher redesign + server / DB move + game fixes
**Server / database**
- Game server: `dept-alan-bone-vault.trycloudflare.com:7777` (EndlessConfig.SERVERS). ⚠ trycloudflare = TCP only, SA-MP needs UDP (use a playit UDP tunnel).
- MySQL: `xyz.gl.at.ply.gg:45678`, db/user `crmp` – launcher (EndlessConfig) and force.pwn (MYSQL_*).
- `CSettings.h`: `szIp[35]` → `szIp[128]` (the 38-character host name was cut off → no connection).
- RakNet (`RakClient.cpp`, `RakPeer.cpp`): every non-numeric address is resolved (before only names not starting with 0-2).
- Voice (`voice/Network.cpp`): host names are resolved (inet_addr only understands numbers).

**Multi-touch with the joystick** – Android gave every extra finger to the control that was already held (joystick,
steering, ALT), so the game never saw it. `gui/util/TouchPassthroughView.kt` (lowest child of the HUD) now hands
fingers that miss every HUD control to the game, and `NvEventQueueActivity.onTouch` gives Android pointer ids to the
3 free game slots instead of using the id as the slot.

**No fire button with a gun** – GTA's `CWidgetButtonAttack::Update` puts the icon of the weapon in hand on the button;
those icons are not in our cache → invisible button. `WidgetGta.cpp` hooks `CWidgetButtonAttack::Update` and
`CWidgetButtonTargeting::Update` and puts the glass fire / fist / aim icons back. New icon `GRX_ICON_FIRE`
(`tools/gen_grand_icons.py`, appended to `GrandWidgetIcons.h`).

**Infinia** – used the old Cloudflare Worker, which checks tokens against its own database → every call failed with your
database. `endless/InfiniaDirectDb.kt` implements every Infinia action on MySQL (tables `infinia_*`, created automatically,
photos stored as JPEG). `InfiniaApi` uses it when `USE_DIRECT_DB = true`. Admin = `accounts.pAdmin > 0`.

**Launcher UI** (ENDLESS branding, new dark / red-orange futuristic design, package `com.enrp.launcher.ui`)
- `Ui.kt` (kit: colours, scaling, buttons, inputs, dialogs), `UiIcon.kt` (line icons in code), `CitySkyline.kt`
  (animated night city – also used by the spawn + loading screens), `UiViews.kt` (logo, suit figure, barcode, signal).
- Home: log in / sign up (password strength, repeat password, Privacy + EULA, remember me, forgot password), account chip,
  live online count + ping (SA-MP UDP query, database fallback), PLAY, Discord / Rules / Reports / Support.
- Choose your city, Server rules (`assets/endless/rules.json`, searchable, REPORT link per rule), Player reports,
  Your characters (tap = select, hold = delete) + Create character (citizen ID preview, dice, gender, age 18-80, origin).
- Settings panel recoloured; Privacy / EULA viewer is dark now.

**Characters**
- New names are also checked against the game `accounts` table (a free launcher name could log into someone else's progress).
- Deleting a character removes only the launcher row; the game account stays, so the name stays reserved.
- `endless_characters.age / origin` → force.pwn sets pAge / pNational on the first join.

**force.pwn**: MYSQL_* settings, age / origin, `endless_player_reports` table, admin commands `/lreports`, `/lreport <id>`,
`/laccept <id> <punishment>`, `/lreject <id> <reason>`, admin chat alert when new launcher reports arrive.

## New name tag + Family War red zone
**Name tag** (`playertags.cpp` `CPlayerTags::DrawFull`), top → bottom:
`Name_Surname` · `[ family name ]` dark box (only in a family) · HP (+ armour) bar · `[ADMIN]` red box (only admins) `[id]` `[31 LVL]` yellow box.
The VIP / typing / AFK / mute / voice icons are kept.
- Data comes from the server: custom RPC **320** (`RPC_PLAYER_INFO`, packet 251): uint16 id, uint8 admin, int32 level,
  uint8 len + name, uint8 len + family (cp1251). Stored per id together with the name, so a reused id never shows old data.
- force.pwn `PTag_Tick` (every 2 s): sends a player's data to everyone when admin / level / family changes, and sends
  everybody's data to a player who just logged in. Nothing else has to call it.
- The old 3D label "Family: …" under players is switched off (`ENDLESS_OLD_FAMILY_LABEL 0` at the top of force.pwn).

**Family War red zone** – `FWVW_USE_GANGZONE` is 1 now. The launcher's gang-zone code was made safe first
(`net/GangZonePool.cpp`: lock around every access, bad coordinates ignored / min-max fixed, max 1024 zones).
When a Family War starts the area blinks red on the radar and the map for everyone (also for players who spawn later);
it disappears when the 15-minute war ends. The right-side box (Until the end mm:ss + top 3 families with kills)
is shown while the player is inside the war area – unchanged, it already works like the screenshot.

## Fix: "The game files are temporarily unavailable" (sometimes)
Cause: cache.zip is on Dropbox. Dropbox now and then answers with a web page (traffic limit / "too many requests" 429,
temporary 404 or 5xx, the expiring `st=` token in the shared link) instead of the file. The launcher stopped at the
FIRST such answer with that message. In addition, when Android storage was "not ready" for a moment right after
opening the app, every file counted as missing and players with a complete game were sent to the download.
`EndlessCacheDownloader`:
- Retries up to 8+ times with a growing pause and resumes where it stopped.
- Tries several addresses of the same file: `dl.dropboxusercontent.com`, the link without `st=`, the original link,
  plus `EndlessConfig.CACHE_ZIP_MIRRORS` (add a second host there – strongly recommended).
- Checks that the file really starts as a zip ("PK"); a web page is never saved as the cache any more.
- A half-downloaded / finished zip from an older `CACHE_VERSION` is deleted instead of being reused.
- Clear final message ("check your internet, press PLAY again – the download continues").
`LoadGameActivity`: waits up to 3 s for the storage before checking files; the download error has a TRY AGAIN button.

## Fix: custom skins (es_*, ids 130xx) drawn white
Checked the uploaded texdb/gta3.img: 43 custom skins (es_akira … es_yukino), each with its own es_*.txd.
All 43 DFFs are valid, all 302 textures are uncompressed A8R8G8B8 (format 21), and every texture the
models use exists in their TXD - the files are fine.
Cause (client): `game/Streaming.cpp` (the client's own RequestModel / RequestModelStream) marked EVERY TXD request as
"loaded" without reading it, because stock mobile models take their textures from the texdb databases. The custom skins
are the only models whose textures are in a real TXD file in the IMG, so their TXD was never read → white model.
Fix: a TXD that is a real file in an IMG (`HasCdPosnAndSize()`) is now requested, read and required before its DFF
(new helper `TxdFileModelOf`). TXD slots without a file are still marked loaded at once – stock models are unchanged.

## Main menu + aircraft joystick
- **Main menu (4-squares button / `/menu`)**: `SideMenu.kt` is now a full-screen menu in place of the side panel:
  Endless Mobile artwork background (`endless_bg`), "NEW SEASON" tag, yellow "OPEN BATTLEPASS" button,
  8 glass tiles (Events, Statistics, Shop, Settings, Family, Organization, My Job, Real Estate) and a bottom bar
  (Daily Tasks, Battlepass, My Pets, Clubs of Interest, Achievements, Contact Administration, Referral System).
  Same UI id (101) and packets. New keys sent with action 10 that the gamemode must handle in
  `EUI_SideMenuClick`: `job`, `house`, `pets`, `clubs`, `achievements`, `referral` (existing: events, stats,
  donate, settings, family, org, tasks, battlepass, report).
- **Helicopter / plane joystick**: native now reports aircraft (CPlane / CHeli vtable) in
  `CHUD::NotifyVehicleState(inVehicle, isDriver, isAircraft)` → `HudManager.onVehicleState(ZZZ)`.
  A pilot gets the glass joystick (left/right = roll/turn, up/down = pitch, via GetSteeringLeftRight/UpDown
  in pad.cpp) instead of the left/right arrows; it stays visible at rest (bottom-left) while flying.
  Car drivers keep the arrows.

## SIGILL in libSCAnd.so at game start (2026-11-14)
Crash: `signal 4 (SIGILL), ILL_ILLOPC` at `base.apk!libSCAnd.so+0x117158`, while the linker ran the library's
constructors (libGTASA needs libSCAnd). In our `jniLibs/arm64-v8a/libSCAnd.so` that address is `b 0xfea6c`, a
valid branch (start of a Rockstar legal-screen string table init; the French text in the registers is that legal
text, NOT an anti-cheat message). So the phone executed bytes that are not the ones we ship.

Fixes:
1. **Launcher loaded the game engine on the home screen.** `Emoji.queueRefresh` used `Samp.activity`; touching the
   Samp class runs `GTASA.<clinit>` = ShadowHook init + libGTASA/libSCAnd/libmultiplayer inside the launcher
   (crash 15:52, HomeActivity). Emoji now uses `Emoji.gameActivity` (WeakReference set in `Samp.onCreate`).
2. **`NativeLibs.kt` – checked loading.** `GTASA.<clinit>` calls `NativeLibs.loadGameLibs()` instead of
   `System.loadLibrary`. Before PLAY starts the game, `NativeLibs.prepare()` (background thread) compares every
   installed game .so (size + CRC-32) with the copy inside the APK. Missing/different → extracted from the APK into
   `noBackupFilesDir/native/<versionCode>/`, verified, made read-only, loaded with `System.load` (the linker matches
   DT_NEEDED by soname, so libGTASA uses that copy).
3. **Crash-loop guard.** A marker is written right before the game starts and deleted once all libraries loaded.
   Marker still there = the last start died inside a library → next start uses fresh private copies of ALL libs.
   Died again → "GAME COULD NOT START" message (restart phone / reinstall / send log) instead of crashing forever.
   Damaged APK itself → "APP DAMAGED – reinstall".
4. `packagingOptions.jniLibs.useLegacyPackaging = true`: libs are extracted at install, not mapped out of base.apk.

Expected CRC of `lib/arm64-v8a/libSCAnd.so` in a built APK: `40545728` (`unzip -v app.apk | grep SCAnd`).

## Fix pass 2026-11-14: invisible skins, dark map, /az crash, freeze when firing
**Invisible new skins (312+ = models 13200+)**
- `game/Streaming.cpp`: a skin .txd that the phone's RenderWare cannot read (PC D3D9 TXD in the IMG) was re-requested
  forever, so the skin's DFF never loaded = invisible ped + endless streaming loop. Such a TXD now counts as loaded
  (log line "TXD … could not be read on this phone"), the model loads and is drawn. If log.txt shows that line, the
  skin's textures must be converted to the mobile format (texdb) to get colours.
- `TryLoadModel`: slept 30 × 100 ms on the game thread without letting the streamer work = 3 s freeze for every model
  that did not load at once (skins, weapons, objects). Now the streamer keeps loading while waiting (max ~1 s) and a
  failed model is not retried for 10 s.
- `game/Core/Store.h`: model stores had no bounds check (one model too many wrote into the next store = random memory
  corruption). Now guarded; `NUM_PED_MODEL_INFOS` 400 → 1200 with a log line when full.

**Map fully dark** – `Mobile/MobileMenu/MobileMenu.cpp`: the map "dark theme" turned EVERY rect drawn during the map
render 85 % black, including the translucent layers over the map tiles and the Family War zone. Only the two exact
frontend colours (grey background, sea) are changed now; the gang-zone rect is never re-coloured (`gMapStyleBypass`)
and its alpha is capped at 0x99.

**/az crash** – the custom admin room (13260) stays. The crash/freeze came from the client: the room's own .txd in
gta_int.img went into the endless TXD re-request loop and `TryLoadModel` froze the game (both fixed above).
force.pwn: `AZ_SAFETY_FLOOR 1` puts 6 stock floor blocks 0.6 m under the room, so nobody falls through if the
room's collision does not load. Client: `CObjectSamp` refuses ped / vehicle / unknown ids for objects.

**Freeze / glitch when firing**
- `game/hooks.cpp`: the `CWeapon::Fire` hook had one parameter too few (member function, `this` missing) → the
  drive-by origin argument was garbage on every shot. Correct signature now. Null checks in bullet sync.
- `java_systems/HUD.cpp`: Java HUD ammo update ran for every bullet of every ped; now only for the local player and
  only when weapon / ammo changed.
- force.pwn: in a green zone EVERY fire press played a locking animation (HANDSCOWER) + opened a dialog → player
  frozen. Now: no lock, short game text, dialog max once per 30 s, not inside a running Family / Van War area.

## HUD money stayed 0 (2026-11-14)
- Client `net/scriptrpc.cpp`: `ScrHaveSomeMoney` (GivePlayerMoney) and `ScrResetMoney` (ResetPlayerMoney) were empty
  (code commented out) → HUD money never changed, and the client reported 0 back to the server, so force.pwn's
  second timer did ResetPlayerMoney + GivePlayerMoney for every player every second. Both RPCs now update the HUD.
- force.pwn: `HudMoney_Tick` (500 ms) sends the exact `pCash` with custom RPC 66 (`RPC_SET_MONEY`) whenever it changes,
  and again after every (re)connect.
- HUD "ID:" shows the real SA-MP player id (`CPlayerPool::GetLocalPlayerID`, refreshed every 2 s). It is 0 when you
  are the first player on the server (chat: `Vlad_Sam[0]`).

## Infinia chat faster (2026-11-14) – `gui/endless/InfiniaPanel.kt`
- Sent messages appear at once (faded until the server confirms; "⚠ not sent – tap to retry" on error) instead of
  after send + next check.
- Open chat checks for new messages every 1.5 s (was 3 s) and immediately after sending; only one check at a time
  (overlapping checks could add the same message twice); messages are de-duplicated by id.
- Messages list (inbox) and the unread badge refresh every 5 s while open (before: only when reopened).

## Fix pass 2026-11-15: gun fire system, crashes, PURPLE theme

**Gun fire (native)**
- `game/hooks.cpp` `CWeapon::FireInstantHit` hook: the local shot was thrown away and re-fired through
  `CPedSamp::FireInstant()` with target = null and a bone as origin -> lock-on target and real crosshair direction
  lost, bullets missed. Now the game's own arguments are kept; the hook only marks the shooter for bullet sync.
  Remote players are still fired only from bullet sync; actors / other peds behave normally.
- `CWeapon::FireSniper` hook: same pass-through (was re-fired with null target and always returned 1).
- Bullet sync sender: `vecOffset` is now the hit point relative to the hit entity (SA-MP / open.mp format). The world
  end point was sent, so the server's offset check dropped player / vehicle hits (OnPlayerWeaponShot / damage).
  Missed shots send the real end point instead of an invalid colpoint.
- Bullet sync receiver (`net/remoteplayer.cpp`): null checks (streamed-out shooter / target = crash), the hit offset is
  stored (remote bullets always went to the entity centre) and the ray goes 0.25 m past the surface so it really hits.
- `CWeapon::Fire` was redirected (Weapon.cpp) AND inline-hooked again (hooks.cpp) -> two patches on one function.
  Second hook removed, HUD ammo update moved into the redirect, only for the local player.
- `Weapon.cpp` rocket launcher: the close-range check was inverted (`dist <= 8 && !IsPed()`), so it never fired while a
  target was locked. First-person AK/M4: ray was 3 m long and in-range hits were discarded (inverted check) - fixed,
  and first-person shots now send bullet sync too.
- Damage hook: weapon table read one past the end (`>` -> `>=`); fall / explosion / car damage (no player sender)
  crashed in `strcpy(GetPlayerName(INVALID))`.

**Other crashes / leaks (Java)**
- `SalaryNotify`: a new non-daemon Timer thread per payday was never stopped -> daemon timer that cancels itself.
- `TheftAuto`, `Samwill`, `Notification`: `countDownTimer!!` after it was set to null elsewhere -> null-safe.

**PURPLE theme (all original art, no third-party assets)**
- Launcher (`ui/Ui.kt` palette): violet -> fuchsia gradients, purple panels / fields / borders, lavender info text,
  new `Ui.ACCENT / ACCENT2 / ACCENT_DEEP`; selections, back buttons, checkboxes, server / character highlights use it.
  Errors / offline / ban stay red. Animated city background recoloured (violet sky, magenta aurora, purple sun).
- Home screen: round social buttons column on the right (Discord / Telegram / Website, only when configured).
- In-game touch buttons: `tools/gen_grand_icons.py` draws dark-violet discs with a violet -> fuchsia rim and inner glow,
  bigger white icons; FIRE and TARGET are highlighted. `GrandWidgetIcons.h` regenerated (icon ids unchanged).
- Java HUD glass (`grx_glass_circle/rect/pill`), in-game glass panels (`GlassColors`), `colorAccent`: purple.
- Map: violet background + sea, legend panel with a violet accent strip and scroll bar.

## Premium pass 2026-11-15 (original art only)
- New game buttons: voice chat push-to-talk now has a mic icon (native `WIDGET_PHONE`, `GRX_ICON_MIC` appended last).
- HUD quick-action row (top right): PHONE (`/phone`), EMOTES (`/anim`), SIREN (`/siren`, only while driving).
  Commands are constants at the top of `HudManager.kt` (`CMD_PHONE`, `CMD_ANIM`, `CMD_SIREN`) - match them to force.pwn.
- New icons drawn by `tools/gen_grand_icons.py`: grx_ic_phone / anim / siren / mic.
- Launcher PLAY button: pulsing purple glow + light sweep animation.

## Premium launcher redesign 2026-11-15
- Every launcher screen uses the Endless Mobile key art (`endless_bg.webp`, own artwork) through `LiveImageView`
  (slow live drift + light particles) with a dark top/bottom shade; the drawn city is only a fallback.
  Inner screens get a darker shade so cards stay readable. `EndlessActivity.BASE_CHILDREN` = 4 (bg, shade, footer, content).
- Home: account chip (avatar + name) top-left, round Rules / Reports / Support / Settings buttons top-right,
  server bar bottom-left (status ring, name, online + ping, CHANGE), big PLAY bottom-right with glow + light sweep,
  social column on the right. The middle stays clear for the logo in the key art.
- Sign-in: the generic feature list / slogan removed; the key art shows on the left, the card on the right.
- "Powered by ENRP Studios" small in the bottom-left corner of every launcher screen.

## "Less AI look" pass 2026-11-15
- Icons: launcher icons (`ui/UiIcon.kt`) and all HUD / in-game button icons are Font Awesome Free 6.5.1 glyphs now
  (`res/font/fa_solid.ttf`, `fa_brands.ttf`). Real Discord / Telegram logos on the social buttons.
  Pedals, steering wheel, siren and crouch keep their drawn versions (not in Font Awesome Free).
- In-game buttons: flat solid discs, no glossy shine; FIRE and TARGET filled violet.
- Fonts: headings Bebas Neue (upright, no fake italic), all other text Inter. Licences: `assets/endless/licenses.txt`
  (show it in Settings / About - CC BY 4.0 requires the Font Awesome credit).
- Background: no floating particles. Your own screenshot as `res/drawable-nodpi/launcher_photo.jpg` replaces the key art
  on every screen and on the loading screen automatically.
- Copy: removed the marketing lines on the sign-in card.

## Final check 2026-11-15
- Settings > Legal: new "Licenses" button (assets/endless/licenses.txt) - the Font Awesome CC BY 4.0 credit.
- Checked: all changed C++ files pass a 64-bit syntax check; all changed Kotlin files parse with the Kotlin 2.0 compiler
  (no syntax errors; full type check needs the Android SDK = Android Studio build); changed XML files are valid;
  resource names are valid; native icon ids unchanged (GRX_ICON_MIC appended last).
- Test on a phone before release: shooting (pistol, AK aim, shotgun, rocket, sniper) against another player,
  HUD quick buttons (top right) not covering game buttons, long titles with the new heading font.
