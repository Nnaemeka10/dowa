#!/bin/sh
# Dowa backend entrypoint: self-update the standalone yt-dlp binary on every
# start (native `yt-dlp -U` — no pip involved), then hand off to node via exec
# so SIGTERM reaches the server directly (graceful shutdown).
set -eu

YTDLP_BIN="${YTDLP_PATH:-yt-dlp}"

if [ "${SKIP_YTDLP_UPDATE:-false}" != "true" ]; then
  echo "[dowa] startup update check: yt-dlp -U ..."
  if "$YTDLP_BIN" -U >/tmp/yt-dlp-update.log 2>&1; then
    echo "[dowa] yt-dlp $("$YTDLP_BIN" --version) ready"
  else
    # Offline / GitHub hiccup / read-only install — keep the bundled version.
    echo "[dowa] update check failed; continuing with $("$YTDLP_BIN" --version 2>/dev/null || echo 'unknown version')"
    tail -n 3 /tmp/yt-dlp-update.log || true
  fi
else
  echo "[dowa] SKIP_YTDLP_UPDATE=true — using bundled yt-dlp $("$YTDLP_BIN" --version 2>/dev/null || echo 'unknown version')"
fi

exec "$@"
