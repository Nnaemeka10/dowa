import { afterAll, describe, expect, it } from "vitest";
import { buildApp } from "./app.js";
import { TEST_API_KEY } from "./test-setup.js";

const app = await buildApp();
afterAll(async () => {
  await app.close();
});

describe("GET /health", () => {
  it("is public and reports engine status", async () => {
    const res = await app.inject({ method: "GET", url: "/health" });
    expect(res.statusCode).toBe(200);
    const body = res.json();
    expect(["ok", "degraded"]).toContain(body.status);
    expect(body).toHaveProperty("uptime_seconds");
  });
});

describe("authentication", () => {
  it("rejects extraction without an API key", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/v1/extract",
      payload: { url: "https://example.com/video" },
    });
    expect(res.statusCode).toBe(401);
    expect(res.json().error).toBe("Unauthorized");
  });

  it("rejects a wrong API key on stream", async () => {
    const res = await app.inject({
      method: "GET",
      url: "/api/v1/stream/0b1c2d3e-4f5a-4b6c-8d7e-9f8a7b6c5d4e",
      headers: { "x-api-key": "wrong-key-wrong-key" },
    });
    expect(res.statusCode).toBe(401);
  });
});

describe("POST /api/v1/extract validation", () => {
  it("rejects non-http(s) URLs with a clean 400", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/v1/extract",
      headers: { "x-api-key": TEST_API_KEY },
      payload: { url: "not-a-url", preferred_quality: "720p" },
    });
    expect(res.statusCode).toBe(400);
    expect(res.json().error).toBe("ValidationError");
  });

  it("rejects a non-boolean force_proxy", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/v1/extract",
      headers: { "x-api-key": TEST_API_KEY },
      payload: { url: "https://example.com/v", force_proxy: "yes" },
    });
    expect(res.statusCode).toBe(400);
  });
});

describe("GET /api/v1/stream/:fileId", () => {
  it("rejects non-UUID params (traversal defense)", async () => {
    const res = await app.inject({
      method: "GET",
      url: "/api/v1/stream/not-a-uuid",
      headers: { "x-api-key": TEST_API_KEY },
    });
    expect(res.statusCode).toBe(400);
  });

  it("rejects encoded traversal attempts", async () => {
    const res = await app.inject({
      method: "GET",
      url: "/api/v1/stream/..%2F..%2Fetc%2Fpasswd",
      headers: { "x-api-key": TEST_API_KEY },
    });
    expect([400, 404]).toContain(res.statusCode);
  });

  it("404s a well-formed but unknown token", async () => {
    const res = await app.inject({
      method: "GET",
      url: "/api/v1/stream/0b1c2d3e-4f5a-4b6c-8d7e-9f8a7b6c5d4e",
      headers: { "x-api-key": TEST_API_KEY },
    });
    expect(res.statusCode).toBe(404);
    expect(res.json().error).toBe("NotFound");
  });
});

describe("rate limiting", () => {
  it("throttles after the configured budget", async () => {
    const statuses: number[] = [];
    for (let i = 0; i < 6; i++) {
      const res = await app.inject({
        method: "GET",
        url: "/health",
        remoteAddress: "10.9.9.9", // isolated bucket for this test
      });
      statuses.push(res.statusCode);
    }
    expect(statuses.slice(0, 5)).toEqual([200, 200, 200, 200, 200]);
    expect(statuses[5]).toBe(429);
    expect(statuses).toHaveLength(6);
  });
});
