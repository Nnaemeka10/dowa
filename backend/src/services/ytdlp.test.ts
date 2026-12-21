import { describe, expect, it } from "vitest";
import { chooseFormat, classifyYtDlpError, type YtDlpFormat } from "./ytdlp.js";

const f = (over: Partial<YtDlpFormat>): YtDlpFormat => ({
  format_id: "x",
  url: "https://cdn.example/v.mp4",
  ext: "mp4",
  vcodec: "avc1.640028",
  acodec: "mp4a.40.2",
  height: 360,
  protocol: "https",
  ...over,
});

describe("classifyYtDlpError", () => {
  it("detects rate limits", () => {
    expect(classifyYtDlpError("ERROR: HTTP Error 429: Too Many Requests")).toBe("rate_limit");
  });
  it("detects login walls", () => {
    expect(classifyYtDlpError("ERROR: login required to view this post")).toBe("auth");
    expect(classifyYtDlpError("ERROR: Instagram checkpoint required")).toBe("auth");
  });
  it("detects dead links", () => {
    expect(classifyYtDlpError("ERROR: Unsupported URL: https://example.com")).toBe("unsupported");
  });
  it("falls through to other", () => {
    expect(classifyYtDlpError("ERROR: connection reset by peer")).toBe("other");
  });
});

describe("chooseFormat", () => {
  it("picks direct MP4 for single-file platforms (TikTok/IG style)", () => {
    const decision = chooseFormat({ formats: [f({ format_id: "0", height: 720 })] }, null);
    expect(decision?.kind).toBe("direct");
  });

  it("merges when DASH beats the best progressive file (YouTube 1080p)", () => {
    const decision = chooseFormat(
      {
        formats: [
          f({ format_id: "18", height: 360 }),
          f({ format_id: "137", height: 1080, acodec: "none" }),
          f({ format_id: "140", ext: "m4a", vcodec: "none", height: null }),
        ],
      },
      1080,
    );
    expect(decision?.kind).toBe("proxy");
    if (decision?.kind === "proxy") expect(decision.formatSpec).toBe("137+140");
  });

  it("uses progressive 720p when the cap excludes taller DASH streams", () => {
    const decision = chooseFormat(
      {
        formats: [
          f({ format_id: "22", height: 720 }),
          f({ format_id: "137", height: 1080, acodec: "none" }),
          f({ format_id: "140", ext: "m4a", vcodec: "none", height: null }),
        ],
      },
      720,
    );
    expect(decision?.kind).toBe("direct");
    if (decision?.kind === "direct") expect(decision.format.format_id).toBe("22");
  });

  it("'best' prefers the tallest stream even when it needs VP9", () => {
    const decision = chooseFormat(
      {
        formats: [
          f({ format_id: "137", height: 1080, acodec: "none" }),
          f({ format_id: "315", height: 2160, ext: "webm", vcodec: "vp09.00.50.08", acodec: "none" }),
          f({ format_id: "140", ext: "m4a", vcodec: "none", height: null }),
        ],
      },
      null,
    );
    expect(decision?.kind).toBe("proxy");
    if (decision?.kind === "proxy") expect(decision.video.format_id).toBe("315");
  });

  it("returns null for HLS-only content (not a plain MP4 byte stream)", () => {
    expect(chooseFormat({ formats: [f({ protocol: "m3u8_native" })] }, null)).toBeNull();
  });
});
