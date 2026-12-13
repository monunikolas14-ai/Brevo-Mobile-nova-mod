# ENDLESS MOBILE – setup guide

## How it works
**Updated (API migration):** the launcher talks to the **ENDLESS API** (`server/endless-api`, HTTPS), and only that
server talks to MySQL. The APK contains no database login. See **`ENDLESS_API_MIGRATION.md`** for setup.
(The old direct-MySQL mode still exists for *debug* builds only – `endless-db.properties`.)

| Folder | What it is |
|---|---|
| `app/` | Android launcher + game client (package `com.endless.launcher`, name "Endless Mobile") |
| `endless_schema.sql` | Launcher tables (also created automatically on first connect) |
| `gamemode/force.pwn` | Your gamemode with launcher auto-login |
| `tools/make_manifest.py` | Builds the cache (manifest + zips) for the update system |

## 1. Database + API
The database login lives only in `server/endless-api/.env` on the game server (MySQL stays on 127.0.0.1 – remote
MySQL access and the bore.pub tunnel are no longer needed). The APK only knows the API address: `apiUrl` in
`endless.properties`. Full steps: `ENDLESS_API_MIGRATION.md`.
`GAME_ACCOUNTS_TABLE` / `GAME_NAME_COLUMN` (API `.env`) must match the gamemode's player table (default `accounts` / `Name`).

## 2. Texts, pictures and links (all inside the APK)
- EULA / Privacy / Rules: `app/src/main/assets/endless/eula.txt`, `privacy.txt`, `rules.txt`
- Skin lists: `MALE_SKINS` / `FEMALE_SKINS` in `EndlessConfig.kt`.
- Buttons: `TELEGRAM_URL`, `DISCORD_URL`, `WEBSITE_URL` (empty `""` hides the button).
- Server list: `SERVERS` in `EndlessConfig.kt` (already `193.226.78.187:9260`).

## 3. Server online status
The gamemode writes `endless_server_status` (id, online, max_players, updated_at = UNIX time) every 30 s.
A server whose row is older than 2 minutes is shown OFFLINE.

## 4. Game cache download
Zip the content of a working game folder (`Android/data/<package>/files/`: `SAMP/`, `texdb/`, `data/`, `audio/`, `models/` …)
into one file, upload it anywhere that gives a **direct download link**, and put the link in `CACHE_ZIP_URL`
(`EndlessConfig.kt`). Test: opening the link in a browser must start the download immediately.

When a player taps a character, the launcher checks the game files. If they are missing it shows the download screen
(collage fills with colour, `DOWNLOAD xxMB/yyMB`, speed, `%`), then "Unpacking files", then "Loading Map".
The download resumes after a lost connection or when the player presses PLAY again.

Optional per-file updates: set `USE_MANIFEST_UPDATES = true`, run `python3 tools/make_manifest.py <files> <out>`
and upload the output so `CACHE_BASE_URL/manifest.json` and `CACHE_BASE_URL/zip/...` are reachable.

## 5. Optional video background
Put `app/src/main/res/raw/endless_bg.mp4` (home) and/or `endless_bg_purple.mp4` (characters).
Without them, an animated night city (cars, lights, walking people) is drawn in code.

## 6. Gamemode
Compile `gamemode/force.pwn`. Changes:
- `mysql_connect` → your new database.
- `Endless_ReportOnline` writes the player count every 30 s (shown in the launcher server list).
- Server name → ENDLESS MOBILE.
- `OnPlayerRegCheck` → `Endless_OnLaunchCheck`: a launcher character joins without the password dialog **only** within
  3 minutes after pressing it in the launcher, from the same IP. First join registers it with the gender/skin chosen in
  the launcher (same steps as your registration dialog). Anyone else trying that name is kicked.
- Old accounts (not created in the launcher) still get the normal login/registration dialogs.

## Flow
First start → EULA & Privacy (both ticks) → sign-in panel (VK/Google/Telegram/Recover show an error, **Email works**) →
home (profile, server choice, PLAY) → character selection / creation → tap character →
"Checking Available Updates" → download screen (collage fills with colour, %) → "Unpacking files" →
"Loading Map" → in game "Connecting To The Server" → auto-login → **Choose spawn location** → SPAWN → in game.

## 7. Spawn point selection (in the launcher)
Flow: character selection → **SPAWN POINT** screen (`SpawnActivity`) → tap an unlocked card → loading → game →
auto-login → the player spawns at the chosen place. There is **no in-game spawn menu** any more.

| Id | Card | Unlocked when |
|---|---|---|
| 1 | Faction | `pMember > 0` |
| 2 | Railway station | always |
| 3 | Exit point | a saved position in `endless_lastpos` |
| 4 | Apartment | `apartment > 0` |
| 5 | House | `pPhousekey` or `pHomez` is not 255 |
| 6 | Family | the player's family has a family house (`family_system.fam_house >= 0`) |

- The launcher reads these from MySQL (`EndlessDirectDb.spawnOptions`) and writes the choice to
  `endless_characters.spawn_choice` together with the auto-login window (`play()`).
- `force.pwn` reads `spawn_choice` in `Endless_OnLaunchCheck`, checks it again in
  `Endless_SpawnWithLauncherChoice` and spawns there; an option that is no longer valid → normal spawn rules.
  Prisoners always spawn in jail. Normal (non-launcher) accounts use the normal spawn rules.
- The column is added automatically (launcher and gamemode both run `ALTER TABLE ... ADD COLUMN spawn_choice`).
- Card pictures: `res/drawable-nodpi/endless_spawn_card_*.png` (300×420). Replace them with your own art, same names.
- The old in-game `ChooseSpawn` screen is still in the client but the server never opens it.

## 8. Grand Mobile HUD, chat modes, car HUD and game keyboard

### Bug fixes (buttons going invisible)
| File | Fix |
|---|---|
| `cpp/.../game/Widgets/WidgetGta.cpp` | Driving buttons (gas, brake, handbrake, steering, horn) show for the driver **even with the engine off**. Hiding now remembers each button's real position, so buttons can no longer drift off screen and stay invisible. Mic/phone button stays off. |
| `cpp/.../net/localplayer.cpp` | Exit-car button shows while sitting in a vehicle; enter button disappears when you walk away from the car. |
| `cpp/.../java_systems/HUD.cpp` | `toggleAll` also applies chat show/hide changes. |
| `java/.../hud/HudManager.kt` | HUD found by its real id (`hudView`); the startup timer no longer hides the HUD after the game already showed it. |
| `cpp/.../java_systems/Speedometr.cpp` | Engine button sent `/e` (doesn't exist) → now `/engine`. Added `/lk` and `/fm`. Turn signals no longer crash outside a vehicle. |

### Native GTA buttons → glass style
`game/Widgets/GrandWidgetSkin.cpp` puts Grand-style glass textures on the GTA buttons (fist / aim, sprint, enter car,
passenger, gas & brake pedals, handbrake, horn, camera, swim, dive, crouch, nitro, weapon swap).
The textures are inside the APK (`GrandWidgetIcons.h`), so the old cache textures are not used any more.
To change the look: edit `tools/gen_grand_icons.py`, run `python3 tools/gen_grand_icons.py`, rebuild.

### HUD (`res/layout/hud.xml`)
Left column: menu `/menu`, inventory `/inv`, shop `/donate`, GPS `/gps`, help `/report`.
Radar with red health ring (+ blue armour ring), money pill, weapon slot, HP / armour / hunger pill,
logo + ID + name + date bottom left.

### Chat (`res/layout/chat.xml`, `Chat.java`)
- Messages in Live Russia boxes with a coloured bar. The chat button in the input bar switches boxed ↔ plain (saved).
- Input bar: chat mode, input, send, history ▲▼.
- Modes: RP (normal), NRP `/b`, Faction `/r`, Department `/d`, Family `/fam`, Action `/me`, Event `/do`,
  Attempt `/try`, Scream `/s`, Megaphone `/m`. Text that starts with `/` is sent as a command.

### Game keyboard (`GameKeyboard.kt`)
Own keyboard, no Android keyboard: English, Russian, numbers, symbols, shift (double tap = caps lock),
backspace repeats while held, hide, send. GTA buttons are not drawn while it is open.

### Car HUD (`res/layout/speedometr.xml`, `Speedometer.kt`)
Turn left / hazard / turn right, fuel ring, speed `000`, car health ring, engine, lock, FM radio, lights.
Buttons light up when on; turn signals blink.

## 9. Chat auto-hide, background download, updates without uninstall, Play Protect

### Chat
The "TAP TO ENTER" bar and the keyboard hide by themselves after **5 seconds** with no touch or key.
A half-written message is kept and comes back when the chat is opened again. Change `AUTO_HIDE_MS` in `Chat.java`.

### Background cache download
The full cache download now runs in `endless/EndlessCacheService.kt` (foreground service).
- Leave the game during the download: it keeps going, the phone shows a notification with % and speed.
- When it is done: notification "Download complete – tap to play". Tapping it opens the game.
- Android 13+ asks once for the notification permission when the download starts.
- If Android stops the download (app killed, 6 h limit on Android 15+), PLAY continues where it stopped.

### Updating the APK without uninstalling ("package conflicts with an existing package")
Cause: release builds were signed with the **debug key of your PC**. It changes when you build on another PC or reinstall
Android Studio, and Android refuses an update signed with a different key.
Fix:
- `app/endless-release.jks` + `keystore.properties` = one permanent key, used for release **and** debug builds.
- `versionCode` now grows automatically with every build, so a new APK is never "older" than the installed one.

**One last time**: uninstall the old game (it has the old key). From then on every new APK installs over the old one.
**Back up `app/endless-release.jks` and `keystore.properties`.** If you lose them, everybody must uninstall again.
Build with: Build → Build APK(s) (or `gradlew assembleVer_releaseRelease`).

### Play Protect ("app blocked / unsafe app" / failed verification)
Done in the APK:
- Removed permissions the game doesn't use and that Play Protect treats as risky: `REQUEST_INSTALL_PACKAGES`,
  `REQUEST_DELETE_PACKAGES`, `GET_ACCOUNTS`, `RECORD_AUDIO`, `BLUETOOTH`, `REORDER_TASKS`, `CHANGE_NETWORK_STATE`, `CHECK_LICENSE`.
- Release build is not debuggable, is signed with a real key (v1 + v2 + v3), `gwpAsanMode="always"` (debug memory checker) removed.

You must also do (can't be done inside the APK):
1. **Android developer verification.** Since September 2026 Google requires sideloaded apps to come from a verified developer
   (first in Brazil, Indonesia, Singapore, Thailand; worldwide in 2027). Register free at the Android Developer Console
   (or Play Console), verify your identity, and register the package `com.endless.launcher` with the SHA-256 of your key:
   `keytool -list -v -keystore app/endless-release.jks` (password in `keystore.properties`).
2. If Play Protect still warns, send the APK to Google with the Play Protect appeal form for developers.
3. Always give players the **release** APK, not a debug one.

## 10. v4: glass joystick, split radar ring, button fixes, crash fixes, characters in `accounts`

### Characters are saved in `accounts`
`EndlessDirectDb.createCharacter` now writes the character into the gamemode table `accounts` **and** `endless_characters`
in one transaction (both or nothing). Starting values are the same as `PlayerRegisterMySQL` / `OnPlayerConnect`
(level 1, $30,000,000, house key 255, licences, 2 car slots, skin, sex, e-mail, registration date). The row gets a random
password (launcher characters log in through the launcher). Characters made by an older launcher get their `accounts`
row the next time the character list loads. No gamemode change: the existing "hasAccount" branch of
`Endless_OnLaunchCheck` loads the row with `LoginCallback`.

### Glass joystick (`GlassJoystick.kt`, `hud.xml` → `hud_joystick`)
One glass stick bottom-left: walking on foot, steering in a vehicle. The GTA stick and the vehicle steering arrows /
steering wheel are disabled (`WidgetGta.cpp`). Native reads the stick in `pad.cpp` (`GetPedWalk*`, `GetSteering*`)
and respects `TogglePlayerControllable`. The logo / ID / name / date moved to the top right.

### Long press
Long press on the camera area = look behind **only while the finger is held**; lift it = normal camera.
Long press on another player still opens the player-actions menu.

### HUD
- Radar ring is smaller and split: left half = health (red), right half = armour (blue).
- Weapon slot is next to the radar; chat starts further right (no more overlap with the chat button).
- Empty chat lines have no box (the grey bars next to the radar).
- Native glass buttons are 256x256 (power of two). At 192x192 GTA cut them to 128 and only a quarter-circle was drawn.

### Map
The radar opens the map with a 1 s hold. For 1.5 s after the map / pause menu closes the radar cannot reopen it
(it could still think it was held, which reopened the map at once).

### Crash fixes (null checks)
`Speedometr.cpp`, `RadialMenu.cpp`, `Styling.cpp`, `TireShop.cpp`, `SelectEntity.cpp`, `WidgetGta.cpp`,
`hooks.cpp` (fire / damage hooks), `Radar.cpp`, `app_game.cpp`. Removed the per-frame `Log("end")` in `game.cpp`.

## 11. v5: white skins, crashes, animations, dark trees

| Problem | Cause | Fix |
|---|---|---|
| New skins / cars white | TXDs had incomplete mipmap chains; OpenGL ES treats such textures as invalid | All 47 TXDs rewritten: uncompressed 8888, **no mipmaps** (`tools/rwtools.py write_txd`) |
| Game / launcher crashing | 312 MB of new textures (one skin = 23 MB) + streaming memory limit was 0 (= never freed) | Textures now 70 MB (skin ≤ 1.5 MB, car ≤ 3 MB); `CStreaming::GetDesiredStreamingMemory()` sets 192–640 MB by phone RAM (`Streaming.cpp`) |
| Animations not playing | `ApplyAnimation` played the anim in the same frame it requested the IFP block | `CGame::LoadAnimationSync()` waits for the block (`game.cpp`, `PedSamp.cpp`, `CActorPed.cpp`) |
| `airport.ifp` damaged (first 4 KB zero) | broken archive | rebuilt (AIRPORT:thrw_barl_thrw) |
| Dark trees | derevo/bereza/topol/les models: dim prelight + grey material | brighter day/night vertex light, white material (37 models) |
| Wrong objects on the map | duplicate IDE ids | bril_3834/3698/3685 → 13990–13992, DOM_6 → 13993, arz_dd61 → 13994 (CR14.ipl updated); duplicate derevo lines removed from CR8.ide, duplicate package1/para_pack/bb_pickup removed from CR14.ide |

`CACHE_VERSION` is now 3: upload the new cache.zip, then build the APK, so every phone downloads the fixed files once.

## 12. Phone v2 ("APPS" home screen)

Files: `java/.../gui/endless/PhonePanel.kt` (rewritten), `PhoneIcons.kt` (new: icons, Store tile, level ring, status bar – all drawn in code),
gamemode `force.pwn` (phone data + new apps + time-in-game tracking).

Home screen: frosted glass phone in the middle of the screen (no dark background), red close button top right.
Store tile → store, Statistics widget (level ring, exp, time in game today / yesterday / this week) → `/stats`.

| App | What it does (server) |
|---|---|
| GPS | `/gps` |
| Vehicles | `/car` vehicle control (message if you own no vehicle) |
| Home | `/home` marks your house (message if you own none) |
| Vacancies | `/directory` game guide (state jobs / work groups) |
| Business | `/business` (message if you own none) |
| Family | family panel |
| Work Book | in-phone page: organization, rank, level, hours, warnings, house / car / business, licenses |
| Garage | asks for confirmation, then `/getmycar` (marks your car, 300 $) |
| Music | `/play` online radio |
| Auction | GPS (choose "Containers") |
| Dock | Phone (dialer), Contacts, Apps (2nd page: Bank, Organization, Inventory, Licenses, Services, Report, Statistics, Store – also by swiping), Settings, Messages |

Time in game: counted every minute (AFK > 30 s not counted), saved in `accounts.pt_day / pt_today / pt_yday / pt_week / pt_weekid`
(columns are added automatically on server start). Weeks start on Monday (UTC).

## 13. One glass look everywhere + Music app

### Same glass GUI for every panel
- `GlassPanel(shellTitle = "...")` puts a panel in the **glass shell**: the phone's frosted frame, status bar (time, title,
  signal, battery), dark glass screen and the red close button (tap outside also closes). Used by Bank, Organization, Family,
  Inventory, Store, Report and Promo. Inside the shell a panel must size itself with `hostW` / `hostH` (not displayMetrics).
- Purple theme replaced by the phone's neutral glass in all panels (`GlassColors`, side menu, interaction menu).
- Server dialogs (`ShowPlayerDialog`, used by /car, /gps, /directory, /business …) use the same glass:
  `res/drawable-anydpi/dialog_bg.xml`, `dialog_item_btn*.xml`, `dialog_input_bg.xml`, `res/drawable/dialog_*_btn_bg.xml`.

### Music (phone → Music)
- **Search**: any song / artist → results from the Lavalink node (`ytsearch:`, falls back to `ytmsearch:`).
- **Playlists**: `EndlessConfig.MUSIC_PLAYLISTS` (name → search text). Searched again every time Music is opened, so they stay fresh.
- **My Playlist**: ♡ next to any song (or in the player) saves it on the phone; ▶ Play all.
- Player: prev / play-pause / next, progress, auto next song, songs that can't be embedded are skipped.
- Closing the phone keeps the song playing in a **draggable mini player** (✕ stops the music).

Why the video is visible: Lavalink can only send audio to Discord voice channels, it cannot stream into the game.
So the node is used for search, and the song plays in **YouTube's own embedded player** – YouTube only allows that player
when it is visible (min. 200 × 200 px), which is why the Music app and the mini player show the video.

Node settings: `LAVALINK_HOST / PORT / PASSWORD / SECURE` in `EndlessConfig.kt` (now the public node
`lava2.kasawa.pro:2334`). Public nodes go offline or turn YouTube search off sometimes – if search says
"Music server is not answering", put another Lavalink **v4** node with the YouTube plugin there.

## 14. In-game radio player, Fluent 3D emoji everywhere, emoji keyboard, glass notifications

### Music → 📻 Radio (real in-game player, audio only)
Internet radio from the open Radio Browser directory (~50 000 stations): top stations load every time Music opens,
search by station name, genre (tag) or country. Played by Android's MediaPlayer inside the game – no video.
Closing the phone keeps it playing; a small draggable glass pill (📻 name, ⏸, ⏭, ✖) controls it.
YouTube songs still use YouTube's own player (mini player) – audio-only YouTube would need ripping the stream,
which YouTube forbids and which breaks every few weeks.

### Fluent 3D emoji
The APK had no emoji pictures (`assets/fluent3d` was empty), so the phone's normal emoji were shown.
Now `Emoji.kt` downloads the Fluent 3D pictures on demand (CDN: `@lobehub/fluent-emoji-3d`, made from Microsoft
Fluent Emoji, MIT) into `files/fluent3d_cache` – first time a normal emoji may show for a second, then the 3D one.
For an offline / instant version put the pictures in the APK: `python3 tools/fluent3d_convert.py <fluentui-emoji repo> app/src/main/assets/fluent3d`
(then nothing is downloaded). Players see each other's emoji as :codes: → 3D pictures.

### Keyboard
The game keyboard has an emoji key (😀) next to space: 8 pages (smileys, people, hearts, nature, food, sport,
vehicles, objects), all Fluent 3D, category bar at the bottom, ABC back to letters.

### Notifications
Server notifications (`ShowNotification`, all 8 types), the gift notification and every panel notice use the glass
theme: frosted rim, dark glass, coloured dot / line per type (red error, green success, blue info / offers, orange warning),
blue / glass buttons. Russian texts translated.

## 15. Music v3 – audio only (replaces the YouTube / Lavalink player of sections 13–14)
`Music.kt` is now a pure **in-game audio player** (Android MediaPlayer). No video, no WebView, nothing on screen
except the phone's Music app and a small glass pill (🎵 / 📻 title, ⏮ ⏯ ⏭ ✖) while it plays with the phone closed.

- **Songs**: Audius (open music network, free API, direct audio streams): search, 8 playlists from
  `EndlessConfig.MUSIC_PLAYLISTS` ("trending:<genre>" or "search:<text>", reloaded on every open),
  My Playlist (🤍 / ❤️), seek bar, auto-next, unavailable songs are skipped.
- **Radio**: ~50 000 stations from Radio Browser (top list on every open, search by name / genre / country).

Why not Lavalink: Lavalink can only send audio into a Discord voice channel (Opus over Discord's voice
protocol). It has no endpoint a game or phone can play, so it cannot be the audio source for the game.
The Lavalink settings were removed from `EndlessConfig.kt`.

## 12. v16: new skins with their own ids (13200-13244)
| What | Where |
|---|---|
| Skin model limit 350 -> 400 (cache now has 358 skins: 0-311 + 47 new) | `cpp/.../game/Models/ModelInfo.h` (`NUM_PED_MODEL_INFOS`) |
| 47 new skins `es_*.dff` + `es_*.txd` (8888, no mipmaps) added to `texdb/gta3.img`, nothing replaced | `tools/build_custom_skins.py` |
| `SAMP/peds.ide`: lines 13200-13244 added (14000+ is used by CR1.IDE map objects) | cache |
| Server (0.3.7) keeps base skin 7/12, real id sent with Pawn.RakNet (RPC 153 / 32) | gamemode |
Upload the new cache (texdb/gta3.img + SAMP/peds.ide), raise `CACHE_VERSION`, then build this APK.

## 13. v17: new live background
| What | Where |
|---|---|
| Every launcher screen + cache download + in-game loading screen use the ENDLESS picture | `res/drawable-nodpi/endless_bg.webp` (+ `endless_bg_blur.webp`) |
| Never cropped: the whole picture is fitted, free space is filled with a blurred copy with soft edges | `endless/LiveImageView.kt` |
| "Live": slow zoom/drift + floating city lights | `endless/LiveImageView.kt` |
| Cache download: picture is grey and gets its colour left → right with the progress | `LoadGameActivity.kt`, `launcher_load_game_activity.xml` |
| Old Grand collage removed (`endless_collage.webp`), duplicate logo on the home screen hidden | |
To change the picture later: replace `endless_bg.webp` and make `endless_bg_blur.webp` (480 px wide, blurred, ~60 % brightness).

## 14. v18: interiors not showing (cache data fix, CACHE_VERSION 6)
| Problem | Fix |
|---|---|
| The gamemode enters bank, police (MIA), FSB, City Hall, shops etc. with interior 0, but the map placed those rooms in interior 1/5/6/8/10... → the rooms were not drawn | 1103 room objects above z 700 set to interior 13 (= drawn in every interior) in CR2/CR7/CR8/CR14.ipl. 13 objects of overlapping rooms (BSREAL_INT, HANGAR_INTBS, padik) left unchanged |
| `SAMP/gta.dat` loaded `u_interiors.IPL` as an IDE | line disabled (its objects are already in CR14.IPL) |
| id 5505 used twice (arz_dd61 / NFH_mayak_int2) → wrong model in the city | arz_dd61 → 13250 (CR8.ide + CR14.ipl) |
| Rooms that do not exist in this map at all (hospital z 4001, army z 1102, Mass Media, Ministry of Defense, OCG bases, old LSPD/SFPD/LVPD rooms, casinos) | need mapping files - not fixed |

## 15. v19: skin previews, 4 skins removed (CACHE_VERSION 7)
| What | Where |
|---|---|
| Store / inventory show a ready picture for every new skin | `res/drawable-nodpi/eskin_<id>.webp`, `game/gui/endless/Widgets.kt` (`skinSnap`) |
| Removed (nude models): Becca 13206, Sarah 13243, Mai Shiranui 13245, Mai (Stockings) 13246 | `texdb/gta3.img`, `SAMP/peds.ide`, gamemode |
| 43 new skins: 13200-13244 (13206 and 13243 unused) | |

## 16. v20: Google Play preparation
| Fixed in code | Where |
|---|---|
| 64-bit build added (Play rejects 32-bit-only apps; 64-bit-only phones could not install it) | `app/build.gradle` abiFilters |
| Back button / gesture works on Android 16 (target 36 no longer calls onBackPressed) | `BaseActivity.kt` (`onBack()`), `SpawnActivity.kt` |
| super.onCreate() now runs before setContentView (AppCompat) | `BaseActivity.kt` |
| (v32: cleartext HTTP is allowed again – many internet radio stations in the Music app are http only; all app / API traffic uses https) | `AndroidManifest.xml` |
| Unset Telegram / Discord / website links hidden instead of opening a dead link | `HomeActivity.kt`, `EndlessDialogs.kt` |
| "-beta" removed from the release version name | `app/build.gradle` |

| MUST be done before a public release | Why |
|---|---|
| Remove the MySQL login from the app (`EndlessConfig.DB_*`, `EndlessDirectDb.kt`) and use a server API | Anyone can unpack the APK, read the login and change any account / give admin. It is the same login the game server uses. |
| New MySQL password after that | The current one is in every APK already shared |
| Play App Signing + upload key; never put `keystore.properties` / `endless-release.jks` in shared zips | The key was shared |
| `app/google-services.json` for package `com.endless.launcher` | Firebase plugin needs it to build |
| Upload an .aab (Build > Generate Signed App Bundle), not an .apk | Play only accepts bundles for new apps |
| Test the 64-bit build on a real phone | new build type |

## 17. v21: web API instead of direct MySQL
| What | Where |
|---|---|
| The app no longer contains the database login; it calls the ENDLESS web API over HTTPS | `endless/EndlessHttpApi.kt`, `endless/EndlessApi.kt` |
| `EndlessDirectDb.kt` and the MySQL driver removed | `app/build.gradle` |
| API server files + setup guide: PHP hosting `server/endless-api/`, or Cloudflare Workers `server/endless-api-worker/` (README.txt in each) |
| Set the API address before building | `EndlessConfig.API_URL` |
Same password hashes and tables as before: existing accounts and characters keep working.

## 18. v24: professional texts and images
| What | Where |
|---|---|
| All Russian texts players can see in the launcher, download notifications, settings dialog, chat keyboard and player list translated | `ErrorMessage.java`, `InfoMessage.java`, `FileDownloadService.kt`, `LoadApkActivity.kt`, `NicknameValidator.kt`, `values/strings.xml`, `dialog_settings*.xml` |
| Awkward English rewritten (SELECT SERVER, CREATE CHARACTER, Sign in or create an account ...) | launcher layouts |
| Developer details (CACHE_ZIP_URL, API_URL) no longer shown to players, only written to the log | `EndlessCacheDownloader.kt`, `LoadGameActivity.kt`, `EndlessHttpApi.kt` |
| VK / Google / Telegram sign-in buttons hidden (they did nothing) | `HomeActivity.kt` |
| Emoji removed from error dialogs | `endless_dialog_error.xml`, `EndlessDialogs.kt` |
| Real Privacy Policy, End User License Agreement and Server Rules (no placeholders) | `assets/endless/*.txt` |
| Same Privacy Policy / Terms online for the Play Console: https://database-api.bogdansam119.workers.dev/privacy and /terms | `server/endless-api-worker/src/index.js` |
| New app icon (crown + E, adaptive) and Play Store icon 512x512 | `mipmap-*`, `drawable-anydpi/ic_launcher_background.xml` |
| New spawn point pictures in one consistent style | `drawable-nodpi/endless_spawn_card_*.png` |

## 19. v25: whole app in English
All in-game texts translated (448 texts in 49 files): donate shop, tuning, styling, tire shop, car shop, inventory,
daily rewards, treasures, plate registration, interaction menu, duels, sawmill job, salary, old login/registration windows,
skin / accessory / vehicle names. Prices shown with "$". Only the optional Russian keyboard layout keeps Cyrillic letters.

## 20. v26: Indian money format + Endless Pay
| What | Where |
|---|---|
| Money shown as ₹ with Indian grouping (₹12,50,000) everywhere in the app | `gui/endless/Money.kt`, `Glass.kt` (G.money / G.inr), `Samp.kt` (formatter), HUD, panels, shops |
| Server texts with "$" (chat, dialogs, notifications, panels) shown with ₹ automatically | `Money.localize()` in `Emoji.process()` and `Dialog.java` |
| Gamemode formatInt() uses Indian grouping | gamemode |
| ENDLESS PAY app on the phone: balance, pay to mobile number, pay a player, mobile recharge, house bill, organization, transaction history | `gui/endless/EndlessPayPanel.kt`, `PhonePanel.kt`, `PhoneIcons.kt`, `NewUiList.kt`; gamemode bank actions 28 (pay mobile) and 29 (history) |

## 21. v29: INFINIA (in-game social app on the tablet)
| What | Where |
|---|---|
| App UI: feed, stories (24 h), posts + captions, double-tap like, comments, profiles, edit profile + photo, follow / unfollow, followers / following lists, search + explore grid, direct messages, activity, share post to DM, block, report, admin reports | `game/gui/endless/InfiniaPanel.kt` |
| HTTPS client, image loader, in-game camera (PixelCopy of the game picture, no phone gallery) | `game/gui/endless/InfiniaApi.kt` |
| Tablet app icon "Infinia" (first on the second page) | `PhonePanel.kt`, `PhoneIcons.kt`, `res/drawable/eui_infinia.xml` |
| Backend: separate Cloudflare Worker "infinia-api" (same Hyperdrive / database, tables inf_*) | `server/infinia-api/` (README.txt) |
| Address | `EndlessConfig.INFINIA_URL` |
| Privacy policy / EULA mention Infinia content, block and report | `assets/endless/privacy.txt`, `eula.txt` |

## 22. v30: CAMERA and GALLERY apps (tablet)
| What | Where |
|---|---|
| Camera: full-screen viewfinder over the game (you can still move / turn the camera), shutter sound + flash, timer 3 s / 10 s, grid, selfie mode (turn left / right), filters after the shot, save to Gallery, post on Infinia | `game/gui/endless/CameraApp.kt` |
| Gallery: photos by day, full view with next / previous, filters, save a filtered copy, post on Infinia, save to phone (Pictures/Endless Mobile, Android 10+), delete | `game/gui/endless/GalleryPanel.kt`, `GalleryStore.kt` |
| Photos are kept in the game's own folder (files/gallery) – no storage permission needed | `GalleryStore.kt` |
| Infinia: new post / story / profile photo can be taken now or chosen from the Gallery; Infinia shots are also saved to the Gallery | `InfiniaPanel.kt` |
| Selfie camera on the server: phone app keys cam_selfie / cam_left / cam_right / cam_normal | gamemode `Endless_Selfie()` |
| Tablet icons: third row on the second page | `PhonePanel.kt`, `PhoneIcons.kt`, `res/drawable/eui_camera.xml`, `eui_gallery.xml` |

## 23. v31: launcher music
| What | Where |
|---|---|
| Music on the launcher screens and the loading screen, fades out when the player has joined the server | `launcher/endless/LauncherMusic.kt`, `BaseActivity.kt`, `Samp.kt` (hideLoadingScreen) |
| Loops only MUSIC_LOOP_START_MS .. MUSIC_LOOP_END_MS (now 1:27 – 2:08), volume MUSIC_VOLUME | `EndlessConfig.kt` |
| Pauses when the app goes to the background; 🔊 / 🔇 button on the home screen (saved) | `LauncherMusic.kt`, `HomeActivity.kt` |
| THE TRACK: put a file you have the rights to use at `app/src/main/res/raw/launcher_music.mp3` (no file = no music) | `res/raw/` |

## 24. v33: simpler setup
| What | Where |
|---|---|
| Infinia runs inside the existing "database-api" Worker (path /infinia) – no second Worker | `server/database-api/src/index.js`, `EndlessConfig.INFINIA_URL` |
| One file to update on Cloudflare: server/database-api/src/index.js (also starting cash fix + /privacy /terms) | |
| Signing files are back in the project (keystore.properties, app/endless-release.jks) – the project builds as it is. Do not share this zip publicly. | |
| (server/infinia-api and server/endless-api-worker removed – replaced by server/database-api) | |

## 17. Admin zone /az (CACHE_VERSION 11)
| What | Where |
|---|---|
| Admin room model (60 x 45 x 8 m, collision inside the dff, textures 8888 no mipmaps like `rwtools.write_txd`) | `texdb/gta_int.img`: `admin_zone.dff`, `admin_zone.txd` (added, nothing replaced) |
| Object id 13260 | `SAMP/ADMIN_ZONE.IDE` (new), loaded by `SAMP/gta.dat` after `BKUZN.IDE` |
| `gta.dat` loaded `u_interiors.IPL` as an IDE | line disabled again (it was back in the cache) |
| Server places object 13260 at the /az point, world 28800, interior 1 | gamemode `force.pwn` (`AZ_MODEL_ID`, `AdmZone_Build`, `CMD:az`), `/intcycle` helper |
| Interiors not drawn (FSB, bank, PD, City Hall, ...): the live cache did NOT have the v18 fix | 1140 room objects above z 700 -> interior 13 in CR2/CR7/CR8/CR14.ipl (BSREAL_INT, HANGAR_INTBS, padik left: they overlap another room) |
| id 5505 used twice (arz_dd61 / NFH_mayak_int2) | arz_dd61 -> 13250 (CR8.ide + CR8.ipl) |
| News studio (interior 2) and Ground Forces barracks kaz* (interior 1) are under the terrain, so they keep their interior | gamemode now sends players there with interior 2 / 1 |
| Military Unit SF: nothing was mapped at the gamemode point (690,-1330,1102) | new room `military_unit.dff/.txd` (id 13261) in texdb/gta_int.img, placed by the gamemode (`MilUnit_Build`) in interior 15 around the existing entrance, armory, locker and spawn points |
| Custom object ids | `SAMP/ENDLESS_OBJECTS.IDE` (13260 admin_zone, 13261 military_unit) replaces ADMIN_ZONE.IDE; both models double-sided, collision inside the dff |
Upload the new cache.zip first, then build this APK, so every phone downloads the new files once.

## Updating game files (per-file updates)

You only change files and upload a new `cache.zip` – nothing else.

1. Change / add / delete files in your cache folder (e.g. replace `texdb/skin.img`).
2. Zip it again as `cache.zip` and upload it to the cache host
   (same link, or put the new link in `EndlessConfig.CACHE_ZIP_URL`).
3. On PLAY, players see **UPDATE AVAILABLE – Download size: 10.02 MB** and download only the changed files.
   Files you deleted from the zip are deleted on the phone too. `CACHE_VERSION` does not need to be raised.

How it works: the launcher reads only the file list at the end of `cache.zip` (size + CRC-32 of every file),
compares it with the phone, and downloads just the bytes of the changed files (HTTP Range requests). If the
host does not support Range requests, the launcher offers the whole zip as the update instead. Turn the
feature off with `EndlessConfig.AUTO_FILE_UPDATES = false`.

Tip: a changed file inside an `.img` archive changes the whole `.img`, so the update is the size of that `.img`.
