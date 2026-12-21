import { copyFile, mkdtemp, readdir, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { basename, join } from "node:path";
import { PLATFORMS } from "../lib/platform.js";

export type FailureKind = "auth" | "rate_limit" | "other";

export interface CookieLease {
  /** Per-request temp copy passed to yt-dlp (yt-dlp rewrites cookie files on exit). */
  readonly tempPath: string;
  readonly sourceName: string;
  markSuccess(): void;
  markFailure(kind: FailureKind): void;
  dispose(): Promise<void>;
}

export interface PoolOptions {
  rateLimitCooldownMs: number;
  authCooldownMs: number;
}

const COOKIE_FILE_PATTERN = /^cookies.*\.txt$/i;
const PLATFORM_SCOPED = new RegExp(
  `^cookies_(?:${PLATFORMS.filter((p) => p !== "generic").join("|")})(?:_|\\.)`,
  "i",
);

/**
 * Server-side cookie pool. Your burner-account / Playwright cron drops
 * cookies*.txt files into the directory; this class rotates through them
 * per request, cools down files that hit auth/rate-limit walls, and never
 * mutates the originals (each checkout is a disposable copy).
 */
export class CookiePool {
  private readonly state = new Map<string, { cooldownUntil: number }>();
  private readonly cursors = new Map<string, number>();

  constructor(
    private readonly dir: string,
    private readonly options: PoolOptions,
  ) {}

  /**
   * Source files to try in rotation order for a platform. Platform-scoped
   * pools (cookies_instagram_*.txt) win over the generic pool; cooled-down
   * files are skipped. Re-scans the directory every call so cron drops are
   * picked up without a restart.
   */
  async attemptOrder(platform: string): Promise<string[]> {
    let names: string[];
    try {
      names = await readdir(this.dir);
    } catch {
      return []; // directory not mounted yet → cookieless operation
    }

    const eligible = names.filter((n) => COOKIE_FILE_PATTERN.test(n)).sort();
    const specificPrefix = `cookies_${platform}`.toLowerCase();
    const specific = eligible.filter((n) => n.toLowerCase().startsWith(specificPrefix));
    const generic = eligible.filter((n) => !PLATFORM_SCOPED.test(n));
    const pool = specific.length > 0 ? specific : generic;

    const now = Date.now();
    const usable = pool.filter(
      (n) => (this.state.get(join(this.dir, n))?.cooldownUntil ?? 0) <= now,
    );
    if (usable.length === 0) return [];

    const cursorKey = specific.length > 0 ? platform : "generic";
    const cursor = this.cursors.get(cursorKey) ?? 0;
    this.cursors.set(cursorKey, cursor + 1);

    return usable.map((_, i) => join(this.dir, usable[(cursor + i) % usable.length]!));
  }

  async checkout(sourcePath: string): Promise<CookieLease> {
    const tempDir = await mkdtemp(join(tmpdir(), "dowa-cookies-"));
    const tempPath = join(tempDir, "cookies.txt");
    await copyFile(sourcePath, tempPath);

    return {
      tempPath,
      sourceName: basename(sourcePath),
      markSuccess: () => {
        this.state.delete(sourcePath);
      },
      markFailure: (kind) => {
        const cooldown =
          kind === "auth"
            ? this.options.authCooldownMs
            : kind === "rate_limit"
              ? this.options.rateLimitCooldownMs
              : 0;
        if (cooldown > 0) {
          this.state.set(sourcePath, { cooldownUntil: Date.now() + cooldown });
        }
      },
      dispose: async () => {
        await rm(tempDir, { recursive: true, force: true });
      },
    };
  }
}
