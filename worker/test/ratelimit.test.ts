import { describe, expect, it } from "vitest";
import { takeRequest } from "../src/ratelimit";
import { MemoryKV } from "./fakes";

const kv = () => new MemoryKV() as unknown as KVNamespace;
const T0 = Date.UTC(2026, 10, 28, 10, 15, 0);

describe("rate limit", () => {
  it("allows up to the hourly limit, then blocks until the hour ends", async () => {
    const store = kv();
    for (let i = 0; i < 3; i++) expect((await takeRequest(store, "h", { perHour: 3, perDay: 10 }, T0)).ok).toBe(true);
    const blocked = await takeRequest(store, "h", { perHour: 3, perDay: 10 }, T0);
    expect(blocked.ok).toBe(false);
    expect(blocked.retryAfterSec).toBe(45 * 60);
    expect((await takeRequest(store, "h", { perHour: 3, perDay: 10 }, T0 + 45 * 60_000)).ok).toBe(true);
  });

  it("applies the daily limit across hours", async () => {
    const store = kv();
    for (let i = 0; i < 2; i++) expect((await takeRequest(store, "h", { perHour: 5, perDay: 2 }, T0 + i * 3_600_000)).ok).toBe(true);
    expect((await takeRequest(store, "h", { perHour: 5, perDay: 2 }, T0 + 3 * 3_600_000)).ok).toBe(false);
  });

  it("counts each token separately", async () => {
    const store = kv();
    expect((await takeRequest(store, "aaaa", { perHour: 1, perDay: 5 }, T0)).ok).toBe(true);
    expect((await takeRequest(store, "bbbb", { perHour: 1, perDay: 5 }, T0)).ok).toBe(true);
    expect((await takeRequest(store, "aaaa", { perHour: 1, perDay: 5 }, T0)).ok).toBe(false);
  });
});
