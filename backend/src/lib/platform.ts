export const PLATFORMS = ["youtube", "instagram", "facebook", "tiktok", "x", "generic"] as const;
export type Platform = (typeof PLATFORMS)[number];

const HOST_MAP: ReadonlyArray<readonly [Platform, readonly string[]]> = [
  ["youtube", ["youtube.com", "youtu.be", "youtube-nocookie.com"]],
  ["instagram", ["instagram.com", "instagr.am"]],
  ["facebook", ["facebook.com", "fb.watch", "fb.com"]],
  ["tiktok", ["tiktok.com"]],
  ["x", ["x.com", "twitter.com", "t.co"]],
];

export function detectPlatform(url: string): Platform {
  let host: string;
  try {
    host = new URL(url).hostname.toLowerCase();
  } catch {
    return "generic";
  }
  for (const [platform, domains] of HOST_MAP) {
    if (domains.some((d) => host === d || host.endsWith(`.${d}`))) return platform;
  }
  return "generic";
}
