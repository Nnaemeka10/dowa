import helmet from "@fastify/helmet";
import cors from "@fastify/cors";
import rateLimit from "@fastify/rate-limit";
import type { FastifyInstance } from "fastify";
import { env } from "../config/env.js";

/**
 * Registers helmet, CORS and rate limiting on the root instance.
 * Called with `await` directly (not app.register) so hooks apply globally
 * without needing fastify-plugin encapsulation tricks.
 */
export async function applySecurity(app: FastifyInstance): Promise<void> {
  // Pure JSON/media API — no HTML, so CSP is meaningless here. CORP is
  // relaxed so stream URLs can also be opened in a browser for debugging.
  await app.register(helmet, {
    contentSecurityPolicy: false,
    crossOriginResourcePolicy: { policy: "cross-origin" },
  });

  await app.register(cors, {
    origin: true,
    methods: ["GET", "POST", "OPTIONS"],
    allowedHeaders: ["Content-Type", "X-API-Key"],
    maxAge: 86_400,
  });

  // Registered BEFORE the auth hook, so unauthenticated key-guessing spam is
  // still throttled per IP. Authenticated clients get their own budget.
  await app.register(rateLimit, {
    global: true,
    max: env.RATE_LIMIT_MAX,
    timeWindow: env.RATE_LIMIT_WINDOW,
    keyGenerator: (request) => {
      const apiKey = request.headers["x-api-key"];
      return typeof apiKey === "string" && apiKey.length > 0
        ? `key:${apiKey}`
        : `ip:${request.ip}`;
    },
    errorResponseBuilder: (_request, context) => ({
      statusCode: 429,
      error: "TooManyRequests",
      message: `Rate limit exceeded. Try again in ${context.after}.`,
    }),
  });
}
