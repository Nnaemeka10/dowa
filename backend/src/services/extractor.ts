import { stat } from "node:fs/promises";
import { env } from "../config/env.js";
import { ExtractionError, UpstreamError } from "../lib/errors.js";
import { ExecError } from "../lib/exec.js";
import { detectPlatform } from "../lib/platform.js";
import { buildFilename, sanitizeTitle } from "../lib/sanitize.js";
import { Semaphore } from "../lib/semaphore.js";
import type { ExtractBody, ExtractResponse, Quality } from "../schemas/extract.js";
import { CookiePool, type CookieLease } from "./cookie-pool.js";
import { tempStore } from "./temp-store.js";
import {
  chooseFormat,
  classifyYtDlpError,
  downloadMerged,
  fallbackFormatSpec,
  fetchMetadata,
  type YtDlpInfo,
} from "./ytdlp.js";

const extractSemaphore = new Semaphore(env.EXTRACTION_CONCURRENCY);
const mergeSemaphore = new Semaphore(env.MERGE_CONCURRENCY);

export const cookiePool = new CookiePool(env.COOKIES_DIR, {
  rateLimitCooldownMs: env.COOKIE_RATE_LIMIT_COOLDOWN_SECONDS * 1_000,
  authCooldownMs: env.COOKIE_AUTH_COOLDOWN_SECONDS * 1_000,
});

const QUALITY_CAP: Record<Quality, number | null> = {
  best: null,
  "1080p": 1080,
  "720p": 720,
};

interface MetadataResult {
  info: YtDlpInfo;
  lease: CookieLease | null;
}

/**
 * Tries each rotated cookie file, then a cookieless attempt. Auth/rate-limit
 * failures cool that file down and move to the next; unsupported URLs abort
 * immediately (rotating cookies can't fix a dead link).
 */
async function fetchWithRotation(
  url: string,
  platform: string,
  proxyUrl: string | undefined,
): Promise<MetadataResult> {
  const sources = await cookiePool.attemptOrder(platform);
  const attempts: Array<string | null> = [...sources, null];
  let lastFailure: "auth" | "rate_limit" = "auth";

  for (const source of attempts) {
    const lease = source === null ? null : await cookiePool.checkout(source);
    const release = await extractSemaphore.acquire();
    let info: YtDlpInfo;
    try {
      info = await fetchMetadata(url, { cookiesPath: lease?.tempPath, proxyUrl });
    } catch (error) {
      const execError = error instanceof ExecError ? error : null;
      const kind = execError ? classifyYtDlpError(execError.stderr) : "other";
      if (kind === "auth" || kind === "rate_limit") lease?.markFailure(kind);
      await lease?.dispose();

      if (kind === "unsupported") {
        throw new ExtractionError("Unsupported URL, or the content is private/unavailable.");
      }
      if (execError?.timedOut) throw new UpstreamError("Extraction timed out.");
      if (kind === "auth" || kind === "rate_limit") {
        lastFailure = kind;
        continue;
      }
      throw new UpstreamError(execError?.message ?? "yt-dlp extraction failed.");
    } finally {
      release();
    }

    lease?.markSuccess();
    return { info, lease }; // lease stays alive: proxy merges reuse the same session
  }

  throw new ExtractionError(
    lastFailure === "rate_limit"
      ? "All cookie sessions are rate-limited right now. Try again shortly."
      : "This content requires login and no valid cookie session is available.",
  );
}

async function mergeWithRetry(
  url: string,
  primarySpec: string,
  cap: number | null,
  outputPath: string,
  options: { cookiesPath?: string | undefined; proxyUrl?: string | undefined },
  lease: CookieLease | null,
): Promise<void> {
  try {
    await downloadMerged(url, primarySpec, outputPath, options);
    return;
  } catch (error) {
    if (error instanceof ExecError) {
      const kind = classifyYtDlpError(error.stderr);
      if (kind === "auth" || kind === "rate_limit") {
        lease?.markFailure(kind);
        throw new ExtractionError(
          "Download requires a valid login session; the cookie pool is exhausted or rate-limited.",
        );
      }
      if (error.timedOut) throw new UpstreamError("Download/merge timed out.");
    }
    // Chosen format IDs may have expired between metadata and download —
    // one retry with the generic selector before giving up.
    try {
      await downloadMerged(url, fallbackFormatSpec(cap), outputPath, options);
    } catch (retryError) {
      throw new UpstreamError(
        retryError instanceof Error ? retryError.message : "Download/merge failed.",
      );
    }
  }
}

export async function extractVideo(body: ExtractBody, baseUrl: string): Promise<ExtractResponse> {
  const platform = detectPlatform(body.url);
  const proxyUrl =
    env.PROXY_URL && env.PROXY_PLATFORMS.includes(platform) ? env.PROXY_URL : undefined;

  const { info, lease } = await fetchWithRotation(body.url, platform, proxyUrl);
  try {
    const cap = QUALITY_CAP[body.preferred_quality];
    const decision = chooseFormat(info, cap);
    if (!body.force_proxy && !decision) {
      throw new ExtractionError("No downloadable MP4 format found for this content.");
    }

    const title = sanitizeTitle(info.title ?? "video");
    const filename = buildFilename(info.title ?? "video");
    const duration =
      typeof info.duration === "number" && Number.isFinite(info.duration)
        ? Math.max(0, Math.round(info.duration))
        : null;
    const thumbnail = typeof info.thumbnail === "string" ? info.thumbnail : null;
    const common = {
      status: "success" as const,
      title,
      filename,
      platform,
      duration_seconds: duration,
      thumbnail,
    };

    // ── Case A: direct CDN stream (zero server bandwidth) ─────────────────
    if (decision && decision.kind === "direct" && !body.force_proxy) {
      const headers: Record<string, string> = {
        ...(decision.format.http_headers ?? info.http_headers ?? {}),
      };
      // Never leak server-side burner sessions or auth tokens to the phone.
      for (const name of Object.keys(headers)) {
        const lower = name.toLowerCase();
        if (lower === "cookie" || lower === "authorization") delete headers[name];
      }
      const size = decision.format.filesize ?? decision.format.filesize_approx ?? null;
      return {
        ...common,
        mode: "direct",
        download_url: decision.format.url!,
        required_headers: headers,
        size_bytes: size === null ? null : Math.round(size),
        expires_at: null,
      };
    }

    // ── Case B: server-side merge → tokenized one-shot stream ─────────────
    const formatSpec =
      decision && decision.kind === "proxy" ? decision.formatSpec : fallbackFormatSpec(cap);
    const { fileId, filePath } = tempStore.reserve();
    const release = await mergeSemaphore.acquire();
    try {
      await mergeWithRetry(
        body.url,
        formatSpec,
        cap,
        filePath,
        { cookiesPath: lease?.tempPath, proxyUrl },
        lease,
      );
    } catch (error) {
      await tempStore.discard(fileId);
      throw error;
    } finally {
      release();
    }

    const fileStat = await stat(filePath).catch(() => null);
    if (!fileStat || fileStat.size === 0) {
      await tempStore.discard(fileId);
      throw new UpstreamError("Merged file is missing or empty.");
    }
    const entry = tempStore.commit(fileId, filePath, filename, fileStat.size);

    return {
      ...common,
      mode: "proxy",
      download_url: `${baseUrl}/api/v1/stream/${fileId}`,
      required_headers: {},
      size_bytes: entry.sizeBytes,
      expires_at: new Date(entry.expiresAt).toISOString(),
    };
  } finally {
    await lease?.dispose();
  }
}
