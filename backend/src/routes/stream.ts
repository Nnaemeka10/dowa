import { createReadStream } from "node:fs";
import { stat } from "node:fs/promises";
import type { FastifyInstance } from "fastify";
import type { ZodTypeProvider } from "fastify-type-provider-zod";
import { NotFoundError } from "../lib/errors.js";
import { contentDisposition } from "../lib/sanitize.js";
import { streamParamsSchema } from "../schemas/extract.js";
import { tempStore } from "../services/temp-store.js";

export async function streamRoutes(app: FastifyInstance): Promise<void> {
  app.withTypeProvider<ZodTypeProvider>().get(
    "/api/v1/stream/:fileId",
    { schema: { params: streamParamsSchema } },
    async (request, reply) => {
      const { fileId } = request.params;

      // UUID-v4 schema already rejected anything that could traverse paths;
      // the registry lookup means only files we created are ever served.
      const entry = tempStore.get(fileId);
      if (!entry) throw new NotFoundError("Download link expired or already completed.");

      const fileStat = await stat(entry.filePath).catch(() => null);
      if (!fileStat) {
        await tempStore.complete(fileId);
        throw new NotFoundError("File no longer exists on the server.");
      }

      reply
        .header("Content-Type", "video/mp4")
        .header("Content-Disposition", contentDisposition(entry.filename))
        .header("Content-Length", fileStat.size)
        .header("Accept-Ranges", "none")
        .header("Cache-Control", "no-store");

      const stream = createReadStream(entry.filePath);
      stream.on("error", (error) => {
        request.log.error({ err: error, fileId }, "Stream read failed");
        stream.destroy();
      });

      // One-shot: delete only after the response fully flushed. A client
      // abort keeps the file until the TTL sweeper collects it.
      reply.raw.on("finish", () => {
        request.log.info({ fileId, filename: entry.filename }, "Stream completed; temp file deleted");
        void tempStore.complete(fileId);
      });

      return reply.send(stream);
    },
  );
}
