/**
 * Typed application errors. The global error handler in app.ts converts
 * these into the clean JSON contract: { statusCode, error, message, details? }
 */
export class AppError extends Error {
  readonly statusCode: number;
  readonly error: string;
  readonly details?: unknown;

  constructor(message: string, statusCode: number, error: string, details?: unknown) {
    super(message);
    this.name = new.target.name;
    this.statusCode = statusCode;
    this.error = error;
    if (details !== undefined) this.details = details;
  }
}

export class BadRequestError extends AppError {
  constructor(message = "Bad request.", details?: unknown) {
    super(message, 400, "BadRequest", details);
  }
}

export class UnauthorizedError extends AppError {
  constructor(message = "Missing or invalid X-API-Key header.") {
    super(message, 401, "Unauthorized");
  }
}

export class NotFoundError extends AppError {
  constructor(message = "Resource not found.") {
    super(message, 404, "NotFound");
  }
}

/** The URL was understood but extraction is impossible (private, unsupported, geo-blocked...). */
export class ExtractionError extends AppError {
  constructor(message = "Unsupported URL or private post.", details?: unknown) {
    super(message, 422, "ExtractionError", details);
  }
}

/** yt-dlp/ffmpeg crashed or timed out — an upstream failure, not the client's fault. */
export class UpstreamError extends AppError {
  constructor(message = "Upstream extraction service failed.", details?: unknown) {
    super(message, 502, "UpstreamError", details);
  }
}

export function isAppError(value: unknown): value is AppError {
  return value instanceof AppError;
}
