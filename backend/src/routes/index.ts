import type { FastifyInstance } from "fastify";
import { startTempStoreLifecycle } from "../services/temp-store.js";
import { extractRoutes } from "./extract.js";
import { healthRoutes } from "./health.js";
import { streamRoutes } from "./stream.js";

export async function registerRoutes(app: FastifyInstance): Promise<void> {
  await startTempStoreLifecycle(app);
  await app.register(healthRoutes);
  await app.register(extractRoutes);
  await app.register(streamRoutes);
}
