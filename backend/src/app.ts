import Fastify, { type FastifyError } from "fastify";
import {
  hasZodFastifySchemaValidationErrors,
  isResponseSerializationError,
  serializerCompiler,
  validatorCompiler,
} from "fastify-type-provider-zod";
import type { ZodTypeProvider } from "fastify-type-provider-zod";
import { env, isProduction } from "./config/env.js";
import { isAppError } from "./lib/errors.js";
import { applySecurity } from "./plugins/security.js";
import { applyAuth } from "./plugins/auth.js";
import { registerRoutes } from "./routes/index.js";

function buildLogger() {
  if (env.NODE_ENV === "test") return false as const;
  if (isProduction) return { level: env.LOG_LEVEL };
  return {
    level: env.LOG_LEVEL,
    transport: {
      target: "pino-pretty",
      options: { colorize: true, translateTime: "HH:MM:ss", ignore: "pid,hostname" },
    },
  };
}

/** App factory — also imported by vitest via app.inject() (no real socket). */
export async function buildApp() {
  const app = Fastify({
    logger: buildLogger(),
    trustProxy: env.TRUST_PROXY,
    bodyLimit: 1_048_576, // 1 MB is plenty for extraction requests
  }).withTypeProvider<ZodTypeProvider>();

  app.setValidatorCompiler(validatorCompiler);
  app.setSerializerCompiler(serializerCompiler);

  // Global error handler → one clean JSON contract for every failure mode.
  app.setErrorHandler((error: FastifyError, request, reply) => {
    if (isAppError(error)) {
      request.log.warn(
        { statusCode: error.statusCode, error: error.error },
        error.message,
      );
      const payload: Record<string, unknown> = {
        statusCode: error.statusCode,
        error: error.error,
        message: error.message,
      };
      if (error.details !== undefined) payload["details"] = error.details;
      return reply.code(error.statusCode).send(payload);
    }

    if (hasZodFastifySchemaValidationErrors(error)) {
      return reply.code(400).send({
        statusCode: 400,
        error: "ValidationError",
        message: "Request doesn't match the schema.",
        details: { issues: error.validation },
      });
    }

    if (isResponseSerializationError(error)) {
      request.log.error({ err: error }, "Response serialization failed");
      return reply.code(500).send({
        statusCode: 500,
        error: "InternalServerError",
        message: "Response doesn't match the schema.",
      });
    }

    const statusCode =
      typeof error.statusCode === "number" &&
      error.statusCode >= 400 &&
      error.statusCode < 600
        ? error.statusCode
        : 500;

    if (statusCode >= 500) request.log.error({ err: error }, "Unhandled error");

    if (statusCode === 429) {
      return reply.code(429).send({
        statusCode: 429,
        error: "TooManyRequests",
        message: error.message,
      });
    }

    return reply.code(statusCode).send({
      statusCode,
      error: statusCode >= 500 ? "InternalServerError" : (error.code ?? "BadRequest"),
      message:
        statusCode >= 500 ? "An unexpected error occurred." : error.message,
    });
  });

  app.setNotFoundHandler((request, reply) =>
    reply.code(404).send({
      statusCode: 404,
      error: "NotFound",
      message: `Route ${request.method} ${request.url} not found.`,
    }),
  );

  await applySecurity(app);
  applyAuth(app);
  await registerRoutes(app);

  return app;
}
