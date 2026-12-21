import type { FastifyInstance } from "fastify";
import type { ZodTypeProvider } from "fastify-type-provider-zod";
import { z } from "zod";
import { getYtDlpVersion } from "../lib/ytdlp-info.js";

const healthResponseSchema = z.object({
  status: z.enum(["ok", "degraded"]),
  yt_dlp_version: z.string().nullable(),
  uptime_seconds: z.number().int().nonnegative(),
});

/** Public endpoint (no API key) used by the app's "Test Connection" button. */
export async function healthRoutes(app: FastifyInstance): Promise<void> {
  app.withTypeProvider<ZodTypeProvider>().get(
    "/health",
    { schema: { response: { 200: healthResponseSchema } } },
    async () => {
      const version = await getYtDlpVersion();
      const body: z.infer<typeof healthResponseSchema> = {
        status: version !== null ? "ok" : "degraded",
        yt_dlp_version: version,
        uptime_seconds: Math.floor(process.uptime()),
      };
      return body;
    },
  );
}
