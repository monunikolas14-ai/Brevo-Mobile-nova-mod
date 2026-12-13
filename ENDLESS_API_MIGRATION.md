# ENDLESS – moving the launcher from direct MySQL to the HTTPS API

Before: every phone connected to MySQL through the public `bore.pub` TCP tunnel, with the database password inside the
APK. Now: phones talk HTTPS to a small API (`server/endless-api`) that runs **on the game server, next to MySQL**,
and only the API knows the database password.

```
phone ──HTTPS──▶ Cloudflare tunnel / Caddy ──▶ endless-api (127.0.0.1:8787) ──▶ MySQL (127.0.0.1:3306)
phone ──UDP────▶ SA-MP server (unchanged)
```

**Two ways to host the same API** (identical routes, JSON and action code – you can switch any time):

| | A. Node.js on the game server (this file) | B. Cloudflare Worker + Hyperdrive |
|---|---|---|
| guide | steps 1–3 below | `server/endless-api/HYPERDRIVE_SETUP.md` |
| runs | `npm start` next to MySQL | on Cloudflare; MySQL reached through a `cloudflared` tunnel |
| needs | Node.js 18+ on the server + HTTPS in front | Cloudflare account, MySQL with TLS (self-signed OK), Workers Paid recommended |
| good when | you control the server | the server can't run Node / you want Cloudflare's edge + rate limiting |

## 0. Do this first: rotate the leaked secrets
- **MySQL password** – it was in `EndlessConfig.kt` and in every APK built in direct mode. Change it in the DB panel,
  then put the new one in `server/endless-api/.env` (`DB_PASS`) and in `force.pwn` (`MYSQL_PASS`, recompile).
- **Close the bore tunnel** (`bore local 3306 --to bore.pub`) once the API works – MySQL should not be reachable
  from the internet at all. Also remove the `'crmp'@'%'` remote MySQL user if you created it.
- `keystore.properties` + `app/endless-release.jks` contain your signing passwords – keep them out of git/chats.

## 1. Run the API on the game server
Needs Node.js 18+ (`node -v`).

```bash
cd server/endless-api
cp .env.example .env        # then edit: DB_PASS, DB_USER, DB_NAME, SERVER_IDS ...
npm install --omit=dev      # installs mysql2 (the only dependency)
npm test                    # optional: 17 self-tests, no database needed
npm start                   # -> [endless-api] listening on http://127.0.0.1:8787
```
Check: `curl -s http://127.0.0.1:8787/health` → `{"ok":true}` (false = wrong DB settings).

On start the API creates any missing launcher/Infinia tables once (`CREATE TABLE IF NOT EXISTS` / `ADD COLUMN` only –
nothing is dropped or changed). `ENSURE_SCHEMA=0` turns that off.

Keep it running (pick one):
- **pm2**: `npm i -g pm2 && pm2 start src/server.js --name endless-api && pm2 save && pm2 startup`
- **systemd** (`/etc/systemd/system/endless-api.service`):
  ```ini
  [Unit]
  Description=ENDLESS API
  After=network.target mysql.service
  [Service]
  WorkingDirectory=/opt/endless-api
  ExecStart=/usr/bin/node src/server.js
  Restart=always
  User=endless
  [Install]
  WantedBy=multi-user.target
  ```
- **Hosting panel without root**: add `cd server/endless-api && node src/server.js &` to the start script.

## 2. Give it an HTTPS address (pick one)
**A. Cloudflare named tunnel** (no open ports, free HTTPS; recommended for the sandbox):
```bash
cloudflared tunnel login
cloudflared tunnel create endless-api
cloudflared tunnel route dns endless-api api.YOURDOMAIN
cloudflared tunnel run --url http://127.0.0.1:8787 endless-api
```
Keep `TRUST_PROXY=cloudflare` in `.env` (real player IP from `CF-Connecting-IP`).
A *quick* tunnel (`trycloudflare.com`) also works for testing, but its name changes on every restart.

**B. Caddy on a VPS with a domain** (`Caddyfile`): `api.YOURDOMAIN { reverse_proxy 127.0.0.1:8787 }`,
and set `TRUST_PROXY=xff`.

Check from a phone/PC: `curl -s -X POST https://api.YOURDOMAIN/ -d '{"action":"servers"}'`
→ `{"ok":true,"data":[{"id":1,...}]}`.

## 3. Point the APK at it
`endless.properties` (project root):
```
apiUrl=https://api.YOURDOMAIN/
infiniaUrl=
```
(`infiniaUrl` empty = `<apiUrl>/infinia`.) Rebuild. A **release** build stops with a clear message while `apiUrl` is
still the placeholder or not `https://`.

## 4. Existing players
- Accounts created by the direct-MySQL launcher keep working: the API accepts their old password hash and upgrades
  it to salted PBKDF2 at the next login; their saved login token keeps working and is re-stored hashed.
- Accounts made through the *first* Cloudflare Worker (`endless-api-worker.zip`, hash format `pbkdf2$...`) are
  also accepted and upgraded – if their rows are in the database the API uses (that worker pointed at a different
  database; set `PASSWORD_PEPPER` the same as it had, which was empty).
- All password hashes use PBKDF2-SHA256 with exactly 100,000 rounds (the Cloudflare Workers maximum), so the Node
  server, the Worker and the Android debug mode can all read each other's accounts.

## 5. Optional: direct MySQL in a DEBUG build (testing only)
Copy `endless-db.properties.example` → `endless-db.properties`, set `enabled=true` + a **test** DB user, build
`assembleVer_testDebug`. Release builds ignore the file, contain no DB login and no MySQL driver.

## API reference (unchanged request shape)
`POST /` with JSON `{"action": "...", ...}` → `{"ok":true,"data":...}` or `{"ok":false,"error":"..."}`

| action | params | data |
|---|---|---|
| `register` | email, password (6–128) | token |
| `login` | email, password | token (old token of that account stops working) |
| `logout` | token | null |
| `characters` | token | `[{name,sex,skin,level,cash,registered,age,origin}]` |
| `create_character` | token, name (`First_Last`), sex, skin, age, origin | created character |
| `delete_character` | token, name | null |
| `play` | token, name, spawn, ip (optional guess) | `{until}` |
| `spawn_options` | token, name | `{available:[7 bools], coins, jailed}` |
| `servers` | – | `[{id,online,max,up}]` |
| `my_ip` | – | caller's public IPv4 or null |
| `create_report` | token, server_id, reporter, violator, rule, description, proof | report id |
| `my_reports` | token | list of reports |

Infinia: `POST /infinia` `{"action","token","as",...}` – the same 30 actions as `InfiniaDirectDb.kt`;
photos: `GET /infinia/img/<id>` (JPEG, cached forever).

Server-side rules (no longer trusted from the phone): token → owner check on every call; a player can only act on
his own characters; names `First_Last`, letters only, max 24; skin must be one of the starting skins for the chosen
sex (otherwise one is picked); age 18–80; origin 0–10; spawn 0–6 (force.pwn re-checks the place); max characters per
account enforced in a transaction; names that already have game progress are blocked; 5 reports / hour;
login limits (30 / 10 min per IP, 8 wrong passwords / 15 min per e-mail), 5 registrations / hour per IP,
600 requests / min per IP; request size limits; Infinia uploads must be JPEG ≤ 3 MB, 40 / hour.
