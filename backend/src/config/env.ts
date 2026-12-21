import dotenv from "dotenv";
import { z } from "zod";

dotenv.config();

/** Treats empty strings (common in .env files and docker-compose) as unset. */
const emptyToUndefined = (value: unknown): unknown =>
  typeof value === "string" && value.trim() === "" ? undefined : value;

const envSchema = z.object({
  NODE_ENV: z.enum(["development", "production", "test"]).default("development"),
  HOST: z.string().min(1).default("0.0.0.0"),
  PORT: z.coerce.number().int().min(1).max(65535).default(3000),
  LOG_LEVEL: z
    .enum(["fatal", "error", "warn", "info", "debug", "trace", "silent"])
    .default("info"),

  API_KEY: z
    .string()
    .min(16, "API_KEY must be at least 16 characters. Generate one: openssl rand -hex 32"),

  PUBLIC_BASE_URL: z.preprocess(emptyToUndefined, z.url().optional()),
  TRUST_PROXY: z.preprocess(
    (value) =>
      value !== undefined && ["true", "1", "yes"].includes(String(value).toLowerCase()),
    z.boolean(),
  ),

  TEMP_DIR: z.string().min(1).default("/tmp/dowa"),
  TEMP_TTL_MINUTES: z.coerce.number().int().min(1).default(15),
  CLEANUP_INTERVAL_SECONDS: z.coerce.number().int().min(5).default(60),

  RATE_LIMIT_MAX: z.coerce.number().int().min(1).default(30),
  RATE_LIMIT_WINDOW: z.string().min(1).default("1 minute"),

  YTDLP_PATH: z.string().min(1).default("yt-dlp"),
  FFMPEG_PATH: z.string().min(1).default("ffmpeg"),
  EXTRACT_TIMEOUT_MS: z.coerce.number().int().min(1_000).default(120_000),
  MERGE_TIMEOUT_MS: z.coerce.number().int().min(1_000).default(600_000),
  EXTRACTION_CONCURRENCY: z.coerce.number().int().min(1).max(8).default(2),
  MERGE_CONCURRENCY: z.coerce.number().int().min(1).max(8).default(2),

  COOKIES_DIR: z.string().min(1).default("./cookies"),
  COOKIE_RATE_LIMIT_COOLDOWN_SECONDS: z.coerce.number().int().min(0).default(600),
  COOKIE_AUTH_COOLDOWN_SECONDS: z.coerce.number().int().min(0).default(3_600),

  PROXY_URL: z.preprocess(
    emptyToUndefined,
    z
      .string()
      .regex(
        /^(https?|socks5h?):\/\/.+/,
        "PROXY_URL must start with http://, https://, socks5:// or socks5h://",
      )
      .optional(),
  ),
  PROXY_PLATFORMS: z.preprocess(
    (value) =>
      typeof value === "string"
        ? value.split(",").map((p) => p.trim().toLowerCase()).filter((p) => p.length > 0)
        : value,
    z.array(z.string()).default(["instagram", "facebook"]),
  ),
});

const parsed = envSchema.safeParse(process.env);

if (!parsed.success) {
  console.error("❌ Invalid environment configuration:");
  for (const issue of parsed.error.issues) {
    console.error(`  • ${issue.path.join(".") || "(root)"}: ${issue.message}`);
  }
  process.exit(1);
}

export const env = parsed.data;
export type Env = z.infer<typeof envSchema>;
export const isProduction = env.NODE_ENV === "production";
