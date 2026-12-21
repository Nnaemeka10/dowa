import { mkdir } from "node:fs/promises";
import { buildApp } from "./app.js";
import { env } from "./config/env.js";

async function main(): Promise<void> {
  await mkdir(env.TEMP_DIR, { recursive: true });

  const app = await buildApp();

  const shutdown = (signal: string): void => {
    app.log.info({ signal }, "Shutting down Dowa backend");
    app
      .close()
      .then(() => process.exit(0))
      .catch((error: unknown) => {
        app.log.error({ err: error }, "Error during shutdown");
        process.exit(1);
      });
  };
  process.on("SIGINT", () => shutdown("SIGINT"));
  process.on("SIGTERM", () => shutdown("SIGTERM"));

  try {
    await app.listen({ host: env.HOST, port: env.PORT });
    app.log.info(
      {
        tempDir: env.TEMP_DIR,
        cookiesDir: env.COOKIES_DIR,
        proxyConfigured: env.PROXY_URL !== undefined,
        proxyPlatforms: env.PROXY_PLATFORMS,
        publicBaseUrl: env.PUBLIC_BASE_URL ?? "(derived from request Host)",
      },
      "Dowa backend ready",
    );
  } catch (error) {
    app.log.error({ err: error }, "Failed to start server");
    process.exit(1);
  }
}

main().catch((error: unknown) => {
  console.error("Fatal startup error:", error);
  process.exit(1);
});
