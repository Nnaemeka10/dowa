import { describe, expect, it } from "vitest";
import { buildFilename, contentDisposition, sanitizeTitle } from "./sanitize.js";

describe("sanitizeTitle", () => {
  it("strips emojis but keeps Unicode letters", () => {
    expect(sanitizeTitle("Ñandú 视频 🔥🎉 fun")).toBe("Ñandú_视频_fun");
  });

  it("removes filesystem-invalid characters", () => {
    expect(sanitizeTitle('a/b\\c:d*e?f"g<h>i|j')).toBe("a_b_c_d_e_f_g_h_i_j");
  });

  it("caps the title at 80 characters", () => {
    expect(Array.from(sanitizeTitle("x".repeat(300))).length).toBe(80);
  });

  it("falls back to 'video' when nothing survives", () => {
    expect(sanitizeTitle("🔥🔥🔥")).toBe("video");
    expect(sanitizeTitle("")).toBe("video");
  });

  it("prefixes Windows reserved names", () => {
    expect(sanitizeTitle("CON")).toBe("_CON");
  });
});

describe("buildFilename", () => {
  it("appends unix timestamp + collision hash and .mp4", () => {
    expect(buildFilename("My Clip 🔥", 1_700_000_000_000)).toMatch(
      /^My_Clip_1700000000_[0-9a-f]{6}\.mp4$/,
    );
  });
});

describe("contentDisposition", () => {
  it("provides an ASCII fallback plus RFC 5987 UTF-8 name", () => {
    const value = contentDisposition("视频_123.mp4");
    expect(value).toContain('filename="___123.mp4"');
    expect(value).toContain("filename*=UTF-8''");
  });
});
