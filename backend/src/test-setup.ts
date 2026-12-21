import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

/** Runs before every test file — env.ts parses these instead of a real .env. */
export const TEST_API_KEY = "test-api-key-0123456789abcdef";

process.env["NODE_ENV"] = "test";
process.env["API_KEY"] = TEST_API_KEY;
process.env["TEMP_DIR"] = mkdtempSync(join(tmpdir(), "dowa-test-tmp-"));
process.env["COOKIES_DIR"] = mkdtempSync(join(tmpdir(), "dowa-test-cookies-"));
process.env["RATE_LIMIT_MAX"] = "5";
process.env["RATE_LIMIT_WINDOW"] = "1 minute";
process.env["LOG_LEVEL"] = "silent";
