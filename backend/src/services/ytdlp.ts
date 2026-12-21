import { env } from "../config/env.js";
import { execFileAsync } from "../lib/exec.js";

export interface YtDlpFormat {
  format_id: string;
  ext?: string;
  vcodec?: string;
  acodec?: string;
  height?: number | null;
  tbr?: number | null;
  filesize?: number | null;
  filesize_approx?: number | null;
  protocol?: string;
  url?: string;
  http_headers?: Record<string, string>;
  language?: string | null;
  format_note?: string | null;
}

export interface YtDlpInfo {
  id?: string;
  title?: string;
  duration?: number | null;
  thumbnail?: string | null;
  extractor_key?: string;
  http_headers?: Record<string, string>;
  formats?: YtDlpFormat[];
  url?: string;
  ext?: string;
  language?: string | null;
}

export interface RunOptions {
  cookiesPath?: string | undefined;
  proxyUrl?: string | undefined;
}

export function parseInfo(stdout: string): YtDlpInfo {
  const start = stdout.indexOf("{");
  if (start < 0) throw new Error("yt-dlp returned no JSON output");
  const parsed: unknown = JSON.parse(stdout.slice(start));
  if (typeof parsed !== "object" || parsed === null) {
    throw new Error("Unexpected yt-dlp JSON output");
  }
  return parsed as YtDlpInfo;
}

export type YtDlpFailure = "auth" | "rate_limit" | "unsupported" | "other";

/** Maps yt-dlp stderr to a rotation decision for the cookie pool. */
export function classifyYtDlpError(stderr: string): YtDlpFailure {
  if (/too many requests|rate[- ]?limit|http error 429|\b429\b/i.test(stderr)) {
    return "rate_limit";
  }
  if (/login|log in|sign in|checkpoint|private|authentication|cookies/i.test(stderr)) {
    return "auth";
  }
  if (
    /unsupported url|no video formats|video unavailable|not a valid url|unable to extract|has been removed|does not exist|no longer available|content isn't available/i.test(
      stderr,
    )
  ) {
    return "unsupported";
  }
  return "other";
}

function baseArgs(options: RunOptions): string[] {
  const args = [
    "--no-playlist",
    "--socket-timeout", "30",
    "--retries", "3",
    "--fragment-retries", "3",
    "--geo-bypass",
  ];
  // Only override ffmpeg location when explicitly configured; the default
  // "ffmpeg" relies on PATH (passing a bare name to --ffmpeg-location breaks).
  if (env.FFMPEG_PATH !== "ffmpeg") args.push("--ffmpeg-location", env.FFMPEG_PATH);
  if (options.proxyUrl) args.push("--proxy", options.proxyUrl);
  if (options.cookiesPath) args.push("--cookies", options.cookiesPath);
  return args;
}

export async function fetchMetadata(url: string, options: RunOptions): Promise<YtDlpInfo> {
  // "--" ends option parsing: the URL can never be interpreted as a flag.
  const { stdout } = await execFileAsync(
    env.YTDLP_PATH,
    [...baseArgs(options), "--dump-single-json", "--", url],
    { timeoutMs: env.EXTRACT_TIMEOUT_MS },
  );
  return parseInfo(stdout);
}

export async function downloadMerged(
  url: string,
  formatSpec: string,
  outputPath: string,
  options: RunOptions,
): Promise<void> {
  await execFileAsync(
    env.YTDLP_PATH,
    [
      ...baseArgs(options),
      "-f", formatSpec,
      "--merge-output-format", "mp4",
      "--concurrent-fragments", "4",
      "--no-progress",
      "--no-continue",
      "-o", outputPath,
      "--", url,
    ],
    { timeoutMs: env.MERGE_TIMEOUT_MS },
  );
}

/** Generic selector used for force_proxy and as a retry when explicit IDs expire. */
export function fallbackFormatSpec(cap: number | null): string {
  const h = cap === null ? "" : `[height<=${cap}]`;
  return `bv*${h}[vcodec^=avc1]+ba[acodec^=mp4a][language^=en]/bv*${h}[vcodec^=avc1]+ba[acodec^=mp4a]/bv*${h}+ba[language^=en]/bv*${h}+ba/b${h}`;
}

export type FormatDecision =
  | { kind: "direct"; format: YtDlpFormat }
  | { kind: "proxy"; video: YtDlpFormat; audio: YtDlpFormat; formatSpec: string };

const isHttp = (f: YtDlpFormat): boolean => {
  const p = (f.protocol ?? "").toLowerCase();
  return p === "https" || p === "http";
};
const hasVideo = (f: YtDlpFormat): boolean => (f.vcodec ?? "none") !== "none";
const hasAudio = (f: YtDlpFormat): boolean => (f.acodec ?? "none") !== "none";
const heightOf = (f: YtDlpFormat): number => f.height ?? 0;
const bitrateOf = (f: YtDlpFormat): number => f.tbr ?? 0;
const codecRank = (f: YtDlpFormat): number => {
  const v = f.vcodec ?? "";
  if (v.startsWith("avc1")) return 0; // H.264: guaranteed Android hardware decode
  if (v.startsWith("vp09") || v.startsWith("vp9")) return 1;
  if (v.startsWith("av01")) return 2;
  return 3;
};
const audioRank = (f: YtDlpFormat): number => ((f.acodec ?? "").startsWith("mp4a") ? 0 : 1);
const languageRank = (f: YtDlpFormat, defaultLang?: string | null): number => {
  const lang = (f.language ?? "").toLowerCase();
  const note = (f.format_note ?? "").toLowerCase();

  if (!lang) return 1;
  if (lang.startsWith("en") || note.includes("original")) return 0;
  if (defaultLang && lang.startsWith(defaultLang.toLowerCase())) return 1;
  return 2;
};

/**
 * Quality policy (agreed defaults): best ≤ cap, fall downward, never up.
 * Direct MP4 wins ties (zero server bandwidth); proxy merge wins only when
 * it delivers strictly higher resolution than the best progressive file.
 */
export function chooseFormat(info: YtDlpInfo, cap: number | null): FormatDecision | null {
  const formats = (info.formats ?? []).filter(
    (f) => typeof f.format_id === "string" && typeof f.url === "string" && f.url.length > 0,
  );
  const withinCap = (f: YtDlpFormat): boolean => cap === null || heightOf(f) <= cap;

  const progressive = formats.filter(
    (f) => hasVideo(f) && hasAudio(f) && f.ext === "mp4" && isHttp(f) && withinCap(f),
  );
  progressive.sort(
    (a, b) => heightOf(b) - heightOf(a) || codecRank(a) - codecRank(b) || bitrateOf(b) - bitrateOf(a),
  );
  const bestDirect = progressive[0];

  const videos = formats.filter(
    (f) => hasVideo(f) && !hasAudio(f) && (f.ext === "mp4" || f.ext === "webm") && withinCap(f),
  );
  videos.sort(
    (a, b) => heightOf(b) - heightOf(a) || codecRank(a) - codecRank(b) || bitrateOf(b) - bitrateOf(a),
  );
  const bestVideo = videos[0];

  const audios = formats.filter(
    (f) => !hasVideo(f) && hasAudio(f) && (f.ext === "m4a" || f.ext === "webm"),
  );
  audios.sort(
    (a, b) =>
      languageRank(a, info.language) - languageRank(b, info.language) ||
      audioRank(a) - audioRank(b) ||
      bitrateOf(b) - bitrateOf(a),
  );
  const bestAudio = audios[0];

  // Some generic extractors return one direct URL with no formats array.
  if (
    !bestDirect &&
    !bestVideo &&
    typeof info.url === "string" &&
    info.url.length > 0 &&
    (info.ext ?? "mp4") === "mp4"
  ) {
    return {
      kind: "direct",
      format: {
        format_id: "0",
        url: info.url,
        ext: "mp4",
        vcodec: "unknown",
        acodec: "unknown",
        http_headers: info.http_headers,
      },
    };
  }

  if (bestVideo && bestAudio && (!bestDirect || heightOf(bestVideo) > heightOf(bestDirect))) {
    return {
      kind: "proxy",
      video: bestVideo,
      audio: bestAudio,
      formatSpec: `${bestVideo.format_id}+${bestAudio.format_id}`,
    };
  }
  if (bestDirect) return { kind: "direct", format: bestDirect };
  return null;
}
