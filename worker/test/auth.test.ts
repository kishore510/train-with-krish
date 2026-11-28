import { describe, expect, it } from "vitest";
import { authorize, parseHashes, sha256Hex } from "../src/auth";

const TOKEN = "a".repeat(43);

describe("auth", () => {
  it("accepts a token whose hash is listed", async () => {
    const hash = await sha256Hex(TOKEN);
    expect(await authorize(`Bearer ${TOKEN}`, `deadbeef, ${hash.toUpperCase()}`)).toBe(hash);
  });

  it("rejects unknown, malformed and missing tokens", async () => {
    const hash = await sha256Hex(TOKEN);
    expect(await authorize(`Bearer ${"b".repeat(43)}`, hash)).toBeNull();
    expect(await authorize(`Bearer short`, hash)).toBeNull();
    expect(await authorize(`Basic ${TOKEN}`, hash)).toBeNull();
    expect(await authorize(null, hash)).toBeNull();
  });

  it("rejects everything when no hashes are configured", async () => {
    expect(await authorize(`Bearer ${TOKEN}`, undefined)).toBeNull();
    expect(await authorize(`Bearer ${TOKEN}`, "")).toBeNull();
  });

  it("ignores junk in the hash list", () => {
    expect(parseHashes(" x,\n" + "f".repeat(64) + " ,abc")).toEqual(["f".repeat(64)]);
  });
});
