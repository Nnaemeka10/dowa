import { env } from "../config/env.js";
import { execFileAsync } from "./exec.js";

let cachedVersion: string | null = null;

/**
 * Returns the yt-dlp version string (cached after first success), or null if
 * the binary is missing/broken. /health reports "degraded" in that case so
 * the app's "Test Connection" button can surface a useful diagnostic.
 */
export async function getYtDlpVersion(): Promise<string | null> {
  if (cachedVersion !== null) return cachedVersion;
  try {
    const { stdout } = await execFileAsync(env.YTDLP_PATH, ["--version"], {
      timeoutMs: 10_000,
      maxBuffer: 1024 * 1024,
    });
    const version = stdout.trim();
    cachedVersion = version.length > 0 ? version : null;
    return cachedVersion;
  } catch {
    return null;
  }
}
