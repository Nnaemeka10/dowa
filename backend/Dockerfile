# ── Stage 1: compile TypeScript, prune to production deps ────────────────────
FROM node:20-bookworm-slim AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY tsconfig.json ./
COPY src ./src
RUN npm run build && npm prune --omit=dev

# ── Deno binary (yt-dlp EJS: YouTube signature/nsig solving) ─────────────────
# Rolling tag; pin bin-2.x.y if you need fully reproducible builds.
FROM denoland/deno:bin AS deno

# ── Stage 2: lean runtime — standalone yt-dlp + ffmpeg, NO Python/pip ────────
FROM node:20-bookworm-slim AS runtime
ENV NODE_ENV=production

RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY --from=deno /deno /usr/local/bin/deno

WORKDIR /app
COPY --from=build /app/node_modules ./node_modules
COPY --from=build /app/dist ./dist
COPY --from=build /app/package.json ./package.json
COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

# Official standalone binary: fully self-contained (bundles yt-dlp-ejs and all
# deps), self-updates via `yt-dlp -U`. Renaming yt-dlp_linux → yt-dlp is safe:
# the updater detects its variant internally, not from the filename.
# It lives in node-owned /app/bin because self-update writes <exe>.new next to
# the binary and renames over it — that needs WRITE on the DIRECTORY.
ADD --chmod=0755 --chown=node:node \
    https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_linux \
    /app/bin/yt-dlp

RUN chmod +x /usr/local/bin/docker-entrypoint.sh \
    && ln -s /app/bin/yt-dlp /usr/local/bin/yt-dlp \
    && mkdir -p /app/cookies /app/tmp \
    && chown -R node:node /app

USER node
ENV HOST=0.0.0.0 \
    PORT=3000 \
    TEMP_DIR=/app/tmp \
    COOKIES_DIR=/app/cookies \
    YTDLP_PATH=/app/bin/yt-dlp

EXPOSE 3000

HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:'+(process.env.PORT||3000)+'/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"

ENTRYPOINT ["docker-entrypoint.sh"]
CMD ["node", "dist/server.js"]
