import { createHash, timingSafeEqual } from "node:crypto";
import type { FastifyInstance } from "fastify";
import { env } from "../config/env.js";

const PUBLIC_PATHS = new Set(["/health"]);

/**
 * Constant-time comparison. Both sides are SHA-256 digested first so the
 * buffers always have equal length — timingSafeEqual throws on length
 * mismatch, which would otherwise leak the API key's length.
 */
function constantTimeEquals(a: string, b: string): boolean {
  const digestA = createHash("sha256").update(a).digest();
  const digestB = createHash("sha256").update(b).digest();
  return timingSafeEqual(digestA, digestB);
}

export function applyAuth(app: FastifyInstance): void {
  app.addHook("onRequest", async (request, reply) => {
    if (request.method === "OPTIONS") return; // CORS preflight, handled by @fastify/cors

    const path = request.url.split("?")[0] ?? request.url;
    if (PUBLIC_PATHS.has(path)) return;

    const provided = request.headers["x-api-key"];
    if (typeof provided !== "string" || !constantTimeEquals(provided, env.API_KEY)) {
      return reply.code(401).send({
        statusCode: 401,
        error: "Unauthorized",
        message: "Missing or invalid X-API-Key header.",
      });
    }
  });
}
