import { mkdtemp, readFile, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { CookiePool } from "./cookie-pool.js";

const OPTIONS = { rateLimitCooldownMs: 60_000, authCooldownMs: 60_000 };
let dir: string;

beforeEach(async () => {
  dir = await mkdtemp(join(tmpdir(), "dowa-pool-test-"));
});
afterEach(async () => {
  await rm(dir, { recursive: true, force: true });
});

describe("CookiePool", () => {
  it("prefers the platform-specific pool over the generic one", async () => {
    await writeFile(join(dir, "cookies_main.txt"), "a");
    await writeFile(join(dir, "cookies_instagram_burner1.txt"), "b");
    const pool = new CookiePool(dir, OPTIONS);

    expect(await pool.attemptOrder("instagram")).toEqual([
      join(dir, "cookies_instagram_burner1.txt"),
    ]);
    expect(await pool.attemptOrder("youtube")).toEqual([join(dir, "cookies_main.txt")]);
  });

  it("rotates round-robin across requests", async () => {
    await writeFile(join(dir, "cookies_a.txt"), "a");
    await writeFile(join(dir, "cookies_b.txt"), "b");
    const pool = new CookiePool(dir, OPTIONS);

    const first = await pool.attemptOrder("youtube");
    const second = await pool.attemptOrder("youtube");
    expect(first).toHaveLength(2);
    expect(first[0]).not.toBe(second[0]);
  });

  it("cools down failed files, copies leases, and cleans up copies", async () => {
    await writeFile(join(dir, "cookies_a.txt"), "session-a");
    await writeFile(join(dir, "cookies_b.txt"), "session-b");
    const pool = new CookiePool(dir, OPTIONS);

    const order = await pool.attemptOrder("youtube");
    const failing = order[0]!;
    const lease = await pool.checkout(failing);
    expect(await readFile(lease.tempPath, "utf8")).toBe(await readFile(failing, "utf8"));

    lease.markFailure("auth");
    await lease.dispose();

    expect(await pool.attemptOrder("youtube")).toEqual([order[1]!]);
    await expect(readFile(lease.tempPath, "utf8")).rejects.toThrow();
    // Original pool file is untouched.
    expect(await readFile(failing, "utf8")).toBe("session-a");
  });

  it("returns an empty order when the directory doesn't exist", async () => {
    const pool = new CookiePool(join(dir, "missing"), OPTIONS);
    expect(await pool.attemptOrder("instagram")).toEqual([]);
  });
});
