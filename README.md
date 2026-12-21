# Dowa

Ultra-lightweight sideloaded Android video downloader. Share a link from
YouTube / Instagram / Facebook / TikTok / X → a zero-UI trampoline enqueues a
foreground WorkManager job → the file lands in your chosen folder. You never
leave your feed.

- **Android** (`android/`): Kotlin + Jetpack Compose (Material 3), WorkManager,
  Room, DataStore, SAF, Retrofit/OkHttp. minSdk 26, targetSdk 35.
- **Backend** (`backend/`): Node 20 + Fastify v5 + TypeScript (strict) + Zod,
  yt-dlp + ffmpeg + Deno. Dockerised, API-key authenticated.

```
Share sheet ─► ShareReceiverActivity (translucent, finishes instantly)
                     │  enqueue + Toast
                     ▼
              WorkManager (dataSync FGS)
                     │  POST /api/v1/extract  (X-API-Key)
                     ▼
              Fastify ── yt-dlp ──┬─ direct: phone streams from CDN
                                  └─ proxy:  server merges → GET /stream/:uuid
                     │
                     ▼
              SAF DocumentFile ◄── OkHttp byte stream (no double disk write)
                     │
                     ▼
              Room history + progress/completion notification
```

---

## 1. Prerequisites (Linux Mint)

```bash
# System packages
sudo apt update
sudo apt install -y adb ffmpeg curl unzip openjdk-17-jdk

# yt-dlp: already installed globally as a standalone binary (NOT pip).
# The server executes it via PATH — just verify:
yt-dlp --version
command -v yt-dlp           # e.g. /usr/local/bin/yt-dlp
sudo yt-dlp -U              # keep it fresh (sudo: /usr/local/bin is root-owned)

# Recommended: Deno for YouTube signature/nsig solving (Docker already has it)
curl -fsSL https://deno.land/install.sh | sh

# Node 20 LTS via nvm
curl -o- https://raw.githubusercontent.com/nvm-sh/nvm/v0.40.1/install.sh | bash
source ~/.nvm/nvm.sh
nvm install 20 && nvm use 20

# Android SDK: install Android Studio, then SDK Platform 35 + Build-Tools 35.
# CLI-only alternative (after installing cmdline-tools):
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

JDK 17 is required by AGP 8.7. Android Studio's bundled JBR works too.
If the backend ever can't find yt-dlp, set `YTDLP_PATH=/absolute/path/to/yt-dlp`
in `backend/.env`.

---

## 2. Backend: first run

```bash
cd backend
npm install                     # creates package-lock.json — commit it
cp .env.example .env
openssl rand -hex 32            # paste the output into API_KEY in .env
mkdir -p cookies                # optional: burner cookies*.txt go here
npm run dev                     # → http://localhost:3000
```

Verify:

```bash
curl -s http://localhost:3000/health
# {"status":"ok","yt_dlp_version":"2026.x.x","uptime_seconds":3}

npm run typecheck && npm test   # 32 tests, no network or yt-dlp needed
```

Grab your key for the app:

```bash
grep '^API_KEY=' backend/.env | cut -d= -f2-
```

Docker alternative:

```bash
cd backend
cp .env.example .env            # set API_KEY first
mkdir -p cookies
docker compose up -d --build
docker compose logs -f dowa-backend
```

See `backend/README.md` for the cookie pool, residential proxy, and VPS notes.

---

## 3. Android: first build

The Gradle wrapper jar/scripts are binaries and aren't included as text.
Generate them once:

```bash
cd android
# Option A: open android/ in Android Studio → it syncs and creates the wrapper
# Option B: if you have a system Gradle:
gradle wrapper --gradle-version 8.9
```

Point the build at your SDK (Android Studio writes this automatically):

```bash
echo "sdk.dir=$HOME/Android/Sdk" > android/local.properties
```

Run the unit tests:

```bash
cd android
./gradlew :app:testDebugUnitTest     # 19 tests
```

---

## 4. USB debugging workflow (Oppo A72 / Android 12)

**Phone setup (one time):**
1. Settings → About phone → tap **Build number** 7 times.
2. Settings → Additional settings → Developer options → enable **USB debugging**.
3. Plug in via USB, choose **File transfer (MTP)** mode, accept the RSA prompt.

**Every session:**

```bash
adb devices                          # must list your A72 as "device"
adb reverse tcp:3000 tcp:3000        # phone's localhost:3000 → Mint PC:3000
cd android && ./gradlew installDebug
```

Or just: `./scripts/usb-setup.sh`

`adb reverse` is the key trick: the phone reaches your PC's backend at
`http://localhost:3000` **through the USB cable** — no Wi-Fi, no LAN IP, no
firewall rules. It resets when you unplug or restart adb, so re-run it.

**In the app (first launch):**
1. **Select folder** → e.g. `Movies/Dowa` (SAF grant persists across reboots).
2. **Server settings** → URL `http://localhost:3000`, paste your API key,
   pick quality → **Test connection** → **Save**.
3. Tap **Fix** on the battery card (see §6).

**Smoke test:** open YouTube/TikTok → Share → **Dowa**. A toast appears, you
stay in the feed, the notification counts up, and the MP4 lands in your folder.

Watch it work:

```bash
adb logcat -s WM-WorkerWrapper:V VideoDownloadWorker:V OkHttp:V
adb shell dumpsys jobscheduler | grep -i dowa
```

**LAN alternative** (no cable): find your PC IP with `hostname -I`, allow the
port (`sudo ufw allow 3000/tcp` if ufw is active), and set the app's server URL
to `http://192.168.x.x:3000`. Both devices must be on the same network.

---

## 5. Release APK (sideloadable)

**Generate a signing key (one time):**

```bash
cd android/app
keytool -genkeypair -v -keystore dowa-release.jks -alias dowa \
  -keyalg RSA -keysize 2048 -validity 10000

cd ..
cp keystore.properties.example keystore.properties
# edit keystore.properties: storePassword / keyPassword you just chose
```

**Build:**

```bash
cd android
./gradlew assembleRelease
ls -lh app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

R8 full mode + resource shrinking are on. Expect roughly **4–7 MB** with the
full spec stack (Compose + WorkManager + Room + Retrofit + OkHttp). Check:

```bash
du -h app/build/outputs/apk/release/app-release.apk
$HOME/Android/Sdk/build-tools/35.0.0/aapt dump badging \
  app/build/outputs/apk/release/app-release.apk | head -3
```

> Without `keystore.properties` the release build **falls back to debug
> signing** so you always get an installable APK. Switching from a debug-signed
> release to a real-key release changes the signature — uninstall first
> (`adb uninstall com.dowa.app`). Your SAF grant and settings are per-install,
> so you'll re-pick the folder once.

Full check in one command: `./scripts/verify.sh`

---

## 6. ColorOS specifics (Oppo A72)

ColorOS is aggressive about background apps. Do all three:

1. **In-app battery card → Fix** → allow "Ignore battery optimizations".
2. **Autostart:** Settings → Apps → App management → Dowa → allow
   **Auto launch / Autostart**. (On some builds: Phone Manager → Privacy
   permissions → Startup manager.)
3. **Lock in recents:** open Recents, swipe down on Dowa's card → lock icon.

Also useful: Settings → Battery → App battery management → Dowa →
**Allow background activity / Allow foreground activity**.

If a download stalls at "Fetching link…" after the screen locks, it's almost
always #2. WorkManager jobs survive doze, but ColorOS can freeze the whole
process without autostart permission.

---

## 7. VPS migration

1. `openssl rand -hex 32` → `API_KEY` in `backend/.env`.
2. Put TLS in front (Caddy example in `backend/README.md`); bind compose ports
   to `127.0.0.1:3000:3000`.
3. `.env`: `PUBLIC_BASE_URL=https://dowa.example.com`, `TRUST_PROXY=true`.
4. `PROXY_URL=http://user:pass@residential:8000` for Instagram/Facebook
   (datacenter IPs get blocked). Mount your cron-fed `cookies/` volume.
5. In Dowa: Server URL → `https://dowa.example.com`, same API key.

Running node directly on the VPS instead of Docker? Install the same
standalone yt-dlp binary globally and cron `yt-dlp -U` — exact commands in
`backend/README.md` → VPS migration checklist.

Never expose plain HTTP on a VPS — the API key would be sniffable.

---

## 8. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `adb devices` shows `unauthorized` | Accept the RSA prompt on the phone; revoke USB debugging authorizations and replug if needed |
| `adb devices` empty | Use a data-capable cable, MTP mode, `adb kill-server && adb start-server` |
| App: "Can't reach server… adb reverse" | Backend not running, or `adb reverse` lost after replug — re-run it |
| Test connection: 401 | API key mismatch — copy exactly from `backend/.env` |
| Test connection: degraded | Server can't execute yt-dlp: `command -v yt-dlp`, or set `YTDLP_PATH` to the absolute path in `backend/.env` |
| 422 "requires login" | Drop fresh burner `cookies*.txt` into `backend/cookies/`; pool files may be on cooldown |
| 422 right after a site change | yt-dlp outdated: `sudo yt-dlp -U` (dev/VPS) or restart the container (auto-update) |
| YouTube formats missing/slow | Install Deno on the dev machine (Docker image already includes it) |
| Direct download fails, then succeeds "via server" | Expected: CDN IP-locked the link; the worker auto-retried with `force_proxy` |
| Notification never appears | Check Dowa's notification permission; FGS notifications show regardless on 12, but completion posts need it on 13+ |
| Download dies when screen locks | ColorOS: enable Autostart + lock in recents (§6) |
| Dowa not in share sheet | Share → expand/"More" → find Dowa; some apps need a plain-text link (not a "copy link" card) |
| File not in Gallery | SAF writes aren't auto-indexed by MediaStore; open via Dowa's **Open** button or a file manager |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Signature changed (debug↔release key): `adb uninstall com.dowa.app` |
| Release APK won't install | You built without any signing config — this repo falls back to debug signing, so run `assembleRelease` again after syncing Gradle |
| Gradle: "SDK location not found" | Write `android/local.properties` with `sdk.dir=...` |
| Gradle wrapper missing | Open in Android Studio once, or `gradle wrapper --gradle-version 8.9` |

---

## 9. Project layout

```
dowa/
├── backend/          Fastify + yt-dlp service (see backend/README.md)
│   ├── src/{config,lib,plugins,routes,schemas,services}
│   ├── Dockerfile, docker-compose.yml, docker-entrypoint.sh
│   └── scripts/storage_state_to_cookies.py
├── android/          Kotlin + Compose app
│   └── app/src/main/java/com/dowa/app/
│       ├── data/{api,db,download,model,repo,settings}
│       ├── share/    UrlExtractor, ShareReceiverActivity, PendingShare
│       ├── work/     Scheduler, VideoDownloadWorker, Notifications, Factory
│       ├── ui/       MainScreen, ServerSettingsCard, HistoryList, theme
│       └── util/     Format, Intents
└── scripts/          usb-setup.sh, verify.sh
```

## 10. Notes

- **No TODOs, no placeholders.** Every file in this project is complete.
- **Users never log in or upload cookies.** The server rotates a pool of
  burner-account cookie files; see `backend/README.md` for the cron contract.
- **Responsible use:** download only content you have the right to save, and
  respect each platform's terms and creators' rights.
- API contract, error envelope, and cookie/proxy behaviour are documented in
  `backend/README.md`.
