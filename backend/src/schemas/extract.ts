import { z } from "zod";
import { PLATFORMS } from "../lib/platform.js";

export const QUALITIES = ["best", "1080p", "720p"] as const;
export type Quality = (typeof QUALITIES)[number];

export const extractBodySchema = z.object({
  url: z
    .string()
    .min(1)
    .refine((value) => {
      try {
        const parsed = new URL(value);
        return parsed.protocol === "http:" || parsed.protocol === "https:";
      } catch {
        return false;
      }
    }, "url must be a valid http(s) URL"),
  preferred_quality: z.enum(QUALITIES).default("best"),
  force_proxy: z.boolean().default(false),
});
export type ExtractBody = z.infer<typeof extractBodySchema>;

export const extractResponseSchema = z.object({
  status: z.literal("success"),
  mode: z.enum(["direct", "proxy"]),
  title: z.string(),
  filename: z.string(),
  download_url: z.string(),
  platform: z.enum(PLATFORMS),
  duration_seconds: z.number().int().nonnegative().nullable(),
  thumbnail: z.string().nullable(),
  required_headers: z.record(z.string(), z.string()),
  size_bytes: z.number().int().nonnegative().nullable(),
  expires_at: z.string().nullable(),
});
export type ExtractResponse = z.infer<typeof extractResponseSchema>;

/** Strict UUID v4 — the first line of defense against path traversal. */
export const streamParamsSchema = z.object({
  fileId: z
    .string()
    .regex(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
      "fileId must be a UUID v4",
    ),
});
