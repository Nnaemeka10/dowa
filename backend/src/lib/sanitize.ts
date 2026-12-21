import { randomBytes } from "node:crypto";

const INVALID_FS_CHARS = /[<>:"/\\|?*\u0000-\u001F]/g;
// Extended_Pictographic covers emoji glyphs; modifiers/indicators/VS16/ZWJ/keycap
// cover the rest of emoji sequences. Plain digits are intentionally NOT stripped.
const EMOJI_PATTERN =
  /[\p{Extended_Pictographic}\p{Emoji_Modifier}\p{Regional_Indicator}\uFE0F\u200D\u20E3]/gu;
const WINDOWS_RESERVED = /^(con|prn|aux|nul|com[1-9]|lpt[1-9])$/i;

/** Keeps Unicode letters, strips emoji + invalid OS characters, caps at 80 chars. */
export function sanitizeTitle(raw: string, maxLength = 80): string {
  let cleaned = raw
    .normalize("NFKC")
    .replace(EMOJI_PATTERN, "")
    .replace(INVALID_FS_CHARS, " ");
  cleaned = cleaned
    .replace(/\s+/g, "_")
    .replace(/_+/g, "_")
    .replace(/^[._]+|[._]+$/g, "");

  const chars = Array.from(cleaned).slice(0, maxLength);
  let result = chars.join("").replace(/[._]+$/g, "");
  if (result.length === 0) result = "video";
  if (WINDOWS_RESERVED.test(result)) result = `_${result}`;
  return result;
}

/** Sanitized title + unix-seconds + 6-hex collision guard, always .mp4. */
export function buildFilename(title: string, now: number = Date.now()): string {
  const base = sanitizeTitle(title);
  const timestamp = Math.floor(now / 1000);
  const suffix = randomBytes(3).toString("hex");
  return `${base}_${timestamp}_${suffix}.mp4`;
}

/** RFC 5987 header: ASCII fallback + UTF-8 filename for non-Latin titles. */
export function contentDisposition(filename: string): string {
  const asciiFallback = filename.replace(/[^\x20-\x7E]/g, "_").replace(/["\\]/g, "_");
  return `attachment; filename="${asciiFallback}"; filename*=UTF-8''${encodeURIComponent(filename)}`;
}
