import { describe, expect, it } from "vitest";
import { sha256Hex } from "../src/auth";
import { type ClientFactory, type Env, handle } from "../src/index";
import { newCode, normalizeCode } from "../src/invites";
import { MemoryKV } from "./fakes";

const OWNER = "o".repeat(43);
const FRIEND = "f".repeat(43);
const noClaude: ClientFactory = () => {
  throw new Error("Claude must not be called");
};

async function setup() {
  const kv = new MemoryKV();
  const env: Env = {
    ANTHROPIC_API_KEY: "k",
    USER_TOKEN_HASHES: await sha256Hex(OWNER),
    ADMIN_TOKEN_HASHES: await sha256Hex(OWNER),
    RATE_LIMIT: kv as unknown as KVNamespace,
  };
  let now = Date.UTC(2026, 10, 29, 12);
  kv.now = () => now;
  const call = (path: string, init: { token?: string | null; body?: unknown; method?: string; ip?: string } = {}) => {
    const headers: Record<string, string> = { "content-type": "application/json", "cf-connecting-ip": init.ip ?? "1.2.3.4" };
    if (init.token !== null) headers.authorization = `Bearer ${init.token ?? OWNER}`;
    return handle(
      new Request(`https://proxy.example${path}`, {
        method: init.method ?? (init.body === undefined ? "GET" : "POST"),
        headers,
        body: init.body === undefined ? undefined : JSON.stringify(init.body),
      }),
      env,
      { client: noClaude, now: () => now },
    );
  };
  return { kv, env, call, advance: (ms: number) => (now += ms) };
}

async function invite(call: Awaited<ReturnType<typeof setup>>["call"], label = "Asha") {
  const res = await call("/v1/admin/invites", { body: { label } });
  expect(res.status).toBe(200);
  return (await res.json()) as { code: string; id: string; link: string; expiresAt: number };
}

describe("invite codes", () => {
  it("are 12 unambiguous characters in groups of four, and read back loosely", () => {
    const code = newCode();
    expect(code).toMatch(/^[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}$/);
    expect(normalizeCode(` ${code.toLowerCase()} `)).toBe(code.replace(/-/g, ""));
    expect(normalizeCode("ABCD-EFGH-IJK0")).toBeNull(); // I and 0 are never used
    expect(normalizeCode("ABCD")).toBeNull();
  });

  it("let the owner invite a friend, who joins once and can then plan", async () => {
    const { call } = await setup();
    const inv = await invite(call);
    expect(inv.link).toBe(`https://proxy.example/join/${inv.code}`);

    expect((await call("/v1/ping", { token: FRIEND })).status).toBe(401);
    const joined = await call("/v1/redeem", { token: FRIEND, body: { code: inv.code } });
    expect(joined.status).toBe(200);
    expect(await joined.json()).toEqual({ ok: true, label: "Asha" });

    const ping = await call("/v1/ping", { token: FRIEND });
    expect(ping.status).toBe(200);
    expect(((await ping.json()) as { admin: boolean }).admin).toBe(false);

    // Used up: a second phone can't use the same code.
    const again = await call("/v1/redeem", { token: "g".repeat(43), body: { code: inv.code } });
    expect(again.status).toBe(404);
  });

  it("run out after 7 days", async () => {
    const { call, advance } = await setup();
    const inv = await invite(call);
    advance(7 * 86400 * 1000 + 1000);
    expect((await call("/v1/redeem", { token: FRIEND, body: { code: inv.code } })).status).toBe(404);
  });

  it("are listed for the owner, and can be cancelled; members can be removed", async () => {
    const { call } = await setup();
    const a = await invite(call, "Asha");
    const b = await invite(call, "Ben");
    await call("/v1/redeem", { token: FRIEND, body: { code: b.code } });

    const list = (await (await call("/v1/admin/invites")).json()) as { invites: { id: string; label: string }[]; members: { id: string; label: string }[] };
    expect(list.invites.map((i) => i.label)).toEqual(["Asha"]);
    expect(list.members.map((m) => m.label)).toEqual(["Ben"]);
    // Codes themselves are never stored or listed.
    expect(JSON.stringify(list)).not.toContain(a.code);

    expect((await call(`/v1/admin/invites/${a.id}`, { method: "DELETE" })).status).toBe(200);
    expect((await call("/v1/redeem", { token: "h".repeat(43), body: { code: a.code } })).status).toBe(404);

    expect((await call(`/v1/admin/members/${list.members[0]!.id}`, { method: "DELETE" })).status).toBe(200);
    expect((await call("/v1/ping", { token: FRIEND })).status).toBe(401);
  });

  it("can only be managed by an admin phone", async () => {
    const { call } = await setup();
    const inv = await invite(call);
    await call("/v1/redeem", { token: FRIEND, body: { code: inv.code } });
    expect((await call("/v1/admin/invites", { token: FRIEND })).status).toBe(403);
    expect((await call("/v1/admin/invites", { token: FRIEND, body: { label: "x" } })).status).toBe(403);
    expect((await call("/v1/admin/invites", { token: null })).status).toBe(401);
  });

  it("limit tries per address", async () => {
    const { call } = await setup();
    let last = 0;
    for (let i = 0; i < 11; i++) last = (await call("/v1/redeem", { token: FRIEND, body: { code: "2222-2222-2222" } })).status;
    expect(last).toBe(429);
    expect((await call("/v1/redeem", { token: FRIEND, body: { code: "2222-2222-2222" }, ip: "5.6.7.8" })).status).toBe(404);
  });

  it("need a well-formed token and body to redeem", async () => {
    const { call } = await setup();
    expect((await call("/v1/redeem", { token: null, body: { code: "x" } })).status).toBe(400);
    expect((await call("/v1/redeem", { token: FRIEND, body: { nope: 1 } })).status).toBe(400);
  });

  it("have a join page that gives steps and never says whether a code is live", async () => {
    const { call } = await setup();
    const inv = await invite(call);
    const live = await (await call(`/join/${inv.code}`, { token: null })).text();
    const made = await (await call(`/join/2222-2222-2222`, { token: null })).text();
    expect(live).toContain("Paste invite");
    expect(live).toContain(inv.code);
    expect(made.replace("2222-2222-2222", inv.code)).toBe(live);
    expect(await (await call(`/join/<script>`, { token: null })).text()).not.toContain("<script>");
  });
});
