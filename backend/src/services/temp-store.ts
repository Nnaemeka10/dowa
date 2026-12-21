import { randomUUID } from "node:crypto";
import { readdir, unlink } from "node:fs/promises";
import { join } from "node:path";
import type { FastifyInstance } from "fastify";
import { env } from "../config/env.js";

export interface TempEntry {
  fileId: string;
  filePath: string;
  filename: string;
  sizeBytes: number;
  expiresAt: number;
}

/**
 * In-memory registry of tokenized proxy-mode files. Two-phase lifecycle:
 * reserve() names the output before the merge starts (no entry yet → stream
 * 404s during merging), commit() publishes it with a TTL deadline.
 */
export class TempStore {
  private readonly entries = new Map<string, TempEntry>();
  private timer: NodeJS.Timeout | null = null;

  constructor(
    private readonly dir: string,
    private readonly ttlMs: number,
  ) {}

  reserve(): { fileId: string; filePath: string } {
    const fileId = randomUUID();
    return { fileId, filePath: join(this.dir, `dowa-${fileId}.mp4`) };
  }

  commit(fileId: string, filePath: string, filename: string, sizeBytes: number): TempEntry {
    const entry: TempEntry = {
      fileId,
      filePath,
      filename,
      sizeBytes,
      expiresAt: Date.now() + this.ttlMs,
    };
    this.entries.set(fileId, entry);
    return entry;
  }

  get(fileId: string): TempEntry | undefined {
    const entry = this.entries.get(fileId);
    if (!entry) return undefined;
    if (entry.expiresAt <= Date.now()) {
      void this.complete(fileId);
      return undefined;
    }
    return entry;
  }

  /** One-shot semantics: delete registry entry + file (after stream or TTL). */
  async complete(fileId: string): Promise<void> {
    const entry = this.entries.get(fileId);
    if (!entry) return;
    this.entries.delete(fileId);
    try {
      await unlink(entry.filePath);
    } catch {
      // File already gone — nothing to do.
    }
  }

  /** Removes the output AND any yt-dlp intermediates (dowa-<id>.f137.mp4...). */
  async discard(fileId: string): Promise<void> {
    this.entries.delete(fileId);
    let names: string[];
    try {
      names = await readdir(this.dir);
    } catch {
      return;
    }
    for (const name of names) {
      if (!name.startsWith(`dowa-${fileId}`)) continue;
      try {
        await unlink(join(this.dir, name));
      } catch {
        // Ignore races with the TTL sweeper.
      }
    }
  }

  async sweepExpired(): Promise<void> {
    const now = Date.now();
    for (const [fileId, entry] of this.entries) {
      if (entry.expiresAt <= now) await this.complete(fileId);
    }
  }

  /** Registry is memory-only, so any dowa-* file at boot is an orphan. */
  async sweepOrphans(): Promise<void> {
    let names: string[];
    try {
      names = await readdir(this.dir);
    } catch {
      return;
    }
    for (const name of names) {
      if (!name.startsWith("dowa-")) continue;
      try {
        await unlink(join(this.dir, name));
      } catch {
        // Ignore.
      }
    }
  }

  startCleanupTimer(intervalMs: number): void {
    if (this.timer) return;
    this.timer = setInterval(() => {
      void this.sweepExpired();
    }, intervalMs);
    this.timer.unref();
  }

  stopCleanupTimer(): void {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }
}

export const tempStore = new TempStore(env.TEMP_DIR, env.TEMP_TTL_MINUTES * 60_000);

export async function startTempStoreLifecycle(app: FastifyInstance): Promise<void> {
  await tempStore.sweepOrphans();
  tempStore.startCleanupTimer(env.CLEANUP_INTERVAL_SECONDS * 1_000);
  app.addHook("onClose", async () => {
    tempStore.stopCleanupTimer();
  });
}
