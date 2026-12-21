import { access, mkdtemp, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { TempStore } from "./temp-store.js";

let dir: string;

beforeEach(async () => {
  dir = await mkdtemp(join(tmpdir(), "dowa-store-test-"));
});
afterEach(async () => {
  await rm(dir, { recursive: true, force: true });
});

describe("TempStore", () => {
  it("reserve → commit → get → complete is one-shot", async () => {
    const store = new TempStore(dir, 60_000);
    const { fileId, filePath } = store.reserve();
    expect(store.get(fileId)).toBeUndefined(); // not streamable while merging

    await writeFile(filePath, "data");
    store.commit(fileId, filePath, "clip.mp4", 4);
    expect(store.get(fileId)?.filename).toBe("clip.mp4");

    await store.complete(fileId);
    expect(store.get(fileId)).toBeUndefined();
    await expect(access(filePath)).rejects.toThrow();
  });

  it("expires entries after the TTL", async () => {
    const store = new TempStore(dir, 30);
    const { fileId, filePath } = store.reserve();
    await writeFile(filePath, "x");
    store.commit(fileId, filePath, "x.mp4", 1);

    await new Promise((resolve) => setTimeout(resolve, 60));
    expect(store.get(fileId)).toBeUndefined();
    await expect(access(filePath)).rejects.toThrow();
  });

  it("discard removes the output and yt-dlp intermediates", async () => {
    const store = new TempStore(dir, 60_000);
    const { fileId, filePath } = store.reserve();
    const intermediate = filePath.replace(/\.mp4$/, ".f137.mp4");
    await writeFile(filePath, "v");
    await writeFile(intermediate, "v");

    await store.discard(fileId);
    await expect(access(filePath)).rejects.toThrow();
    await expect(access(intermediate)).rejects.toThrow();
  });

  it("sweepOrphans only deletes dowa-* files", async () => {
    const store = new TempStore(dir, 60_000);
    await writeFile(join(dir, "dowa-leftover.mp4"), "old");
    await writeFile(join(dir, "user-file.txt"), "keep");

    await store.sweepOrphans();
    await expect(access(join(dir, "dowa-leftover.mp4"))).rejects.toThrow();
    await expect(access(join(dir, "user-file.txt"))).resolves.toBeUndefined();
  });
});
