# Dowa Backend

Fastify v5 + TypeScript (strict) + yt-dlp/ffmpeg extraction service for the
Dowa Android app. Authenticated with a single `X-API-Key`; users never log in
or upload cookies — the server rotates a pool of burner-account cookie files.

## Endpoints

| Method | Path                  | Auth       | Purpose                                    |
|--------|-----------------------|------------|--------------------------------------------|
| GET    | `/health`             | public     | `{ status, yt_dlp_version, uptime_seconds }` |
| POST   | `/api/v1/extract`     | X-API-Key  | Resolve a share URL → direct or proxy mode |
| GET    | `/api/v1/stream/:id`  | X-API-Key  | One-shot MP4 stream (UUID v4 token, 15-min TTL) |

Errors are always `{ "statusCode": n, "error": "Name", "message": "..." }`
(400 validation, 401 auth, 404 expired token, 422 extraction, 429 rate limit,
502 upstream).

`POST /api/v1/extract` body:

```json
{ "url": "https://...", "preferred_quality": "best | 1080p | 720p", "force_proxy": false }
```

- **direct** — a progressive MP4 exists at the requested quality: the phone
  streams from the CDN using `required_headers` (Cookie/Authorization are
  stripped server-side). Zero server bandwidth.
- **proxy** — DASH merge needed (1080p+ YouTube) or `force_proxy: true`:
  yt-dlp + ffmpeg merge to a temp file, returned as a tokenized
  `/api/v1/stream/<uuid>` URL. Deleted after streaming or after the TTL.
- The Android worker retries with `force_proxy: true` if a direct CDN URL
  rejects the phone (IP-locked links).

## Dev quickstart (Linux Mint)

yt-dlp is already installed globally as a **standalone binary** (not pip) —
the server just executes it via PATH. Nothing to install for it:

```bash
sudo apt install -y ffmpeg
yt-dlp --version            # your existing global binary
command -v yt-dlp           # e.g. /usr/local/bin/yt-dlp
sudo yt-dlp -U              # standalone binaries self-update (sudo: root-owned dir)

# Recommended for YouTube signature solving (matches the Docker image):
curl -fsSL https://deno.land/install.sh | sh

cd backend
npm install                 # generates package-lock.json — commit it
cp .env.example .env
openssl rand -hex 32        # paste into API_KEY in .env
mkdir -p cookies
npm run dev                 # http://localhost:3000
```

> If the server process ever can't find the binary (odd PATH, systemd unit,
> custom install location), set `YTDLP_PATH=/absolute/path/to/yt-dlp` in `.env`.
> The default `YTDLP_PATH=yt-dlp` resolves any global executable.

```bash
npm run typecheck && npm test             # no network or yt-dlp required
curl -s http://localhost:3000/health
curl -s -X POST http://localhost:3000/api/v1/extract \
  -H "X-API-Key: $(grep '^API_KEY=' .env | cut -d= -f2-)" \
  -H "Content-Type: application/json" \
  -d '{"url":"https://www.youtube.com/watch?v=aqz-KE-bpKQ","preferred_quality":"720p"}'
```

USB testing: `adb reverse tcp:3000 tcp:3000` makes the phone see this server
at `http://localhost:3000` — identical for `npm run dev` and Docker.

## Docker

```bash
cd backend
cp .env.example .env                      # set API_KEY first!
mkdir -p cookies
docker compose up -d --build
docker compose logs -f dowa-backend       # watch the startup yt-dlp -U
curl -s http://localhost:3000/health
```

The image is multi-stage: TS compiled in a build stage; the runtime carries
only production `node_modules`, the **official standalone yt-dlp binary**
(no Python/pip), ffmpeg and Deno. Every start runs a best-effort `yt-dlp -U`
(set `SKIP_YTDLP_UPDATE=true` to skip). The binary lives in node-owned
`/app/bin` so the non-root `node` user can self-update it; a
`/usr/local/bin/yt-dlp` symlink is provided for shell convenience. All
capabilities dropped.

## Cookie pool (zero login friction for users)

Drop files into `cookies/` — picked up on the **next request**, no restart:

| Filename pattern            | Pool                          |
|-----------------------------|-------------------------------|
| `cookies_*.txt`             | generic (any platform)        |
| `cookies_instagram_*.txt`   | Instagram-only (preferred)    |
| `cookies_facebook_*.txt`    | Facebook-only (preferred)     |

Behavior: round-robin per request → each request uses a disposable **copy**
(yt-dlp rewrites cookie files; originals are never touched) → auth failures
cool a file down for `COOKIE_AUTH_COOLDOWN_SECONDS` (1 h), rate limits for
`COOKIE_RATE_LIMIT_COOLDOWN_SECONDS` (10 min) → next file is tried
automatically → cookieless attempt last (public content still works).

**Cron contract:** write atomically (temp file + `mv`/`os.replace` in the same
directory). With Playwright burner sessions:

```bash
# your harvest script saves ig-state.json (context.storage_state(path=...)),
# then convert + drop atomically:
python3 scripts/storage_state_to_cookies.py ig-state.json \
    cookies/cookies_instagram_burner1.txt
```

```cron
*/30 * * * * cd /home/you/dowa && python3 harvest-ig.py && python3 backend/scripts/storage_state_to_cookies.py ig-state.json backend/cookies/cookies_instagram_burner1.txt >> cookie-cron.log 2>&1
```

## Residential proxy (VPS datacenter IPs get blocked)

```bash
# .env
PROXY_URL=http://user:pass@residential-proxy.example.com:8000
PROXY_PLATFORMS=instagram,facebook        # default; comma-separated, or empty to disable
```

Only the listed platforms route through the proxy (`--proxy`); YouTube/TikTok
stay on the raw server IP. If a proxied extraction yields an IP-locked CDN
URL, the app's `force_proxy` retry downloads through the server instead.

## VPS migration checklist

1. Strong key: `openssl rand -hex 32` → `API_KEY` in `.env`.
2. TLS in front (API key over plain HTTP is sniffable). Caddy example:
   ```
   dowa.example.com {
       reverse_proxy 127.0.0.1:3000
   }
   ```
3. `docker-compose.yml` ports → `"127.0.0.1:3000:3000"` (no direct exposure).
4. `.env`: `PUBLIC_BASE_URL=https://dowa.example.com` and `TRUST_PROXY=true`
   (real client IPs for rate limiting behind the proxy).
5. `PROXY_URL=...` for Instagram/Facebook; mount your cron-fed `cookies/`.
6. In the Dowa app: Server Base URL → `https://dowa.example.com`, same API key.

**Docker path:** nothing extra — the image ships the standalone binary and
self-updates at every start.

**Bare-metal path (node directly on the VPS, your stated plan):** install the
same standalone binary globally, then keep it fresh with cron:

```bash
sudo curl -fsSL https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_linux \
  -o /usr/local/bin/yt-dlp
sudo chmod a+rx /usr/local/bin/yt-dlp
yt-dlp --version
```

```cron
# root's crontab (sudo crontab -e) — binary is root-owned, so update as root:
15 4 * * * /usr/local/bin/yt-dlp -U >> /var/log/yt-dlp-update.log 2>&1
```

If your service user's PATH doesn't include `/usr/local/bin`, set
`YTDLP_PATH=/usr/local/bin/yt-dlp` in `.env`.

Note: `/extract` intentionally fetches arbitrary authenticated URLs
server-side (that's the product). Keep the API key secret; it is the only
thing standing between the internet and your extractor.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `/health` → `"degraded"` | Server can't execute yt-dlp: `command -v yt-dlp`, or set `YTDLP_PATH` to the absolute path in `.env` |
| 422 "requires login" | drop fresh burner cookies into `cookies/`; all pool files may be on cooldown |
| 422 right after a site change | yt-dlp outdated — `sudo yt-dlp -U` (dev/VPS) or restart the container (auto-update) |
| YouTube formats missing/slow | install Deno (dev); Docker image already includes it |
| Phone can't reach server | same Wi-Fi + `http://<PC-LAN-IP>:3000`, or USB + `adb reverse tcp:3000 tcp:3000` |
| `yt-dlp -U` says no permission | binary/dir is root-owned: `sudo yt-dlp -U` (in Docker this is already handled by `/app/bin` ownership) |
| Startup update fails offline | harmless; set `SKIP_YTDLP_UPDATE=true` for fast offline restarts |
