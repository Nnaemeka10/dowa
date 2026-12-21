import type { FastifyInstance } from "fastify";
import type { ZodTypeProvider } from "fastify-type-provider-zod";
import { env } from "../config/env.js";
import { extractBodySchema, extractResponseSchema } from "../schemas/extract.js";
import { extractVideo } from "../services/extractor.js";

export async function extractRoutes(app: FastifyInstance): Promise<void> {
  app.withTypeProvider<ZodTypeProvider>().post(
    "/api/v1/extract",
    {
      schema: { body: extractBodySchema, response: { 200: extractResponseSchema } },
    },
    async (request) => {
      // PUBLIC_BASE_URL wins (VPS behind TLS); otherwise derive from the
      // request so adb reverse (localhost:3000) and LAN IPs both just work.
      const baseUrl =
        env.PUBLIC_BASE_URL?.replace(/\/+$/, "") ??
        `${request.protocol}://${request.headers.host ?? `localhost:${env.PORT}`}`;
      return extractVideo(request.body, baseUrl);
    },
  );
}
