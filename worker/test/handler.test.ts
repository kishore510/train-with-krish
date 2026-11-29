import Anthropic from "@anthropic-ai/sdk";
import { describe, expect, it } from "vitest";
import { sha256Hex } from "../src/auth";
import { type ClientFactory, DEFAULT_MODEL, type Env, handle } from "../src/index";
import {
  CHECK_IN_SCHEMA,
  MEAL_ITEM_SCHEMA,
  MEAL_PLAN_SCHEMA,
  NUTRITIONIST_DISHES_SCHEMA,
  NUTRITIONIST_IMPORT_SCHEMA,
  NUTRITIONIST_SECTIONS_SCHEMA,
  EXERCISE_IDS,
  WORKOUT_ITEM_SCHEMA,
  WORKOUT_PLAN_SCHEMA,
} from "../src/schemas";
import { MemoryKV } from "./fakes";

const TOKEN = "t".repeat(43);

async function env(): Promise<Env> {
  return {
    ANTHROPIC_API_KEY: "test-key",
    USER_TOKEN_HASHES: await sha256Hex(TOKEN),
    RATE_LIMIT: new MemoryKV() as unknown as KVNamespace,
    LIMIT_PER_HOUR: "2",
  };
}

function fakeClient(onCreate: (params: Record<string, unknown>) => Response | Error) {
  const calls: Record<string, unknown>[] = [];
  const factory: ClientFactory = () =>
    ({
      beta: {
        messages: {
          create: (params: Record<string, unknown>) => {
            calls.push(params);
            const result = onCreate(params);
            return {
              asResponse: () => (result instanceof Error ? Promise.reject(result) : Promise.resolve(result)),
            };
          },
        },
      },
    }) as unknown as Pick<Anthropic, "beta">;
  return { factory, calls };
}

const body = { system: "You plan meals.", messages: [{ role: "user", content: "Plan my week." }] };

function req(path: string, init: { token?: string; body?: unknown; method?: string } = {}) {
  return new Request(`https://proxy.example${path}`, {
    method: init.method ?? (init.body ? "POST" : "GET"),
    headers: { authorization: `Bearer ${init.token ?? TOKEN}`, "content-type": "application/json" },
    body: init.body === undefined ? undefined : JSON.stringify(init.body),
  });
}

describe("handler", () => {
  it("rejects a bad token before anything else", async () => {
    const { factory, calls } = fakeClient(() => new Response("x"));
    const res = await handle(req("/v1/plan/meals", { token: "x".repeat(43), body }), await env(), { client: factory, now: Date.now });
    expect(res.status).toBe(401);
    expect(calls).toHaveLength(0);
  });

  it("answers ping without calling Claude", async () => {
    const { factory, calls } = fakeClient(() => new Response("x"));
    const res = await handle(req("/v1/ping"), await env(), { client: factory, now: Date.now });
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ ok: true, model: DEFAULT_MODEL, admin: false });
    expect(calls).toHaveLength(0);
  });

  it("streams a meal plan with the plan schema and the model chosen by the proxy", async () => {
    const { factory, calls } = fakeClient(() => new Response("event: ping\ndata: {}\n\n"));
    const res = await handle(req("/v1/plan/meals", { body }), await env(), { client: factory, now: Date.now });
    expect(res.status).toBe(200);
    expect(res.headers.get("content-type")).toBe("text/event-stream");
    expect(await res.text()).toContain("event: ping");
    const p = calls[0]!;
    expect(p.model).toBe(DEFAULT_MODEL);
    expect(p.stream).toBe(true);
    expect(p.system).toBe(body.system);
    expect(p.output_config).toEqual({ effort: "medium", format: { type: "json_schema", schema: MEAL_PLAN_SCHEMA } });
    // Haiku has no server-side fallback, so none is asked for.
    expect(p).not.toHaveProperty("fallbacks");
    expect(p).not.toHaveProperty("betas");
  });

  it("uses the model the owner set, with the fallback where the model has one", async () => {
    const { factory, calls } = fakeClient(() => new Response(""));
    const e = { ...(await env()), AI_MODEL: "claude-opus-5-5" };
    await handle(req("/v1/plan/meals", { body }), e, { client: factory, now: Date.now });
    expect(calls[0]!.model).toBe("claude-opus-5-5");
    expect(calls[0]!.fallbacks).toBe("default");
    expect(calls[0]!.betas).toEqual(["server-side-fallback-2026-07-01"]);
  });

  it("ignores an unknown model name and uses the default", async () => {
    const { factory, calls } = fakeClient(() => new Response(""));
    const e = { ...(await env()), AI_MODEL: "gpt-whatever" };
    await handle(req("/v1/plan/meals", { body }), e, { client: factory, now: Date.now });
    expect(calls[0]!.model).toBe(DEFAULT_MODEL);
  });

  it("uses the single-meal schema for swaps", async () => {
    const { factory, calls } = fakeClient(() => new Response(""));
    await handle(req("/v1/plan/meal-item", { body }), await env(), { client: factory, now: Date.now });
    expect((calls[0]!.output_config as { format: { schema: unknown } }).format.schema).toBe(MEAL_ITEM_SCHEMA);
  });

  it.each([
    ["/v1/plan/nutritionist-sections", NUTRITIONIST_SECTIONS_SCHEMA],
    ["/v1/plan/nutritionist-dishes", NUTRITIONIST_DISHES_SCHEMA],
    ["/v1/plan/nutritionist-import", NUTRITIONIST_IMPORT_SCHEMA],
    ["/v1/plan/workout", WORKOUT_PLAN_SCHEMA],
    ["/v1/plan/workout-item", WORKOUT_ITEM_SCHEMA],
    ["/v1/checkin", CHECK_IN_SCHEMA],
  ])("uses its own schema for %s", async (path, schema) => {
    const { factory, calls } = fakeClient(() => new Response(""));
    const res = await handle(req(path, { body }), await env(), { client: factory, now: Date.now });
    expect(res.status).toBe(200);
    expect((calls[0]!.output_config as { format: { schema: unknown } }).format.schema).toBe(schema);
  });

  it("sends nutritionist and check-in schemas without annotation keys and with their definitions", () => {
    for (const s of [NUTRITIONIST_SECTIONS_SCHEMA, NUTRITIONIST_DISHES_SCHEMA, NUTRITIONIST_IMPORT_SCHEMA, CHECK_IN_SCHEMA]) {
      expect(s).not.toHaveProperty("$schema");
      expect(s).not.toHaveProperty("title");
      expect(s.additionalProperties).toBe(false);
      expect(s).toHaveProperty("$defs");
    }
  });

  it("rejects malformed bodies", async () => {
    const { factory } = fakeClient(() => new Response(""));
    const e = await env();
    const bad = [
      {},
      { system: "s", messages: [] },
      { system: "s", messages: [{ role: "assistant", content: "hi" }] },
      { system: "s", messages: [{ role: "user", content: "a" }, { role: "assistant", content: "b" }] },
      { system: "s", messages: [{ role: "user", content: "x".repeat(200_001) }] },
    ];
    for (const b of bad) expect((await handle(req("/v1/plan/meals", { body: b }), e, { client: factory, now: Date.now })).status).toBe(400);
  });

  it("returns 429 with Retry-After once the hourly limit is used", async () => {
    const { factory } = fakeClient(() => new Response(""));
    const e = await env();
    const deps = { client: factory, now: () => Date.UTC(2026, 10, 28, 10, 0, 0) };
    expect((await handle(req("/v1/plan/meals", { body }), e, deps)).status).toBe(200);
    expect((await handle(req("/v1/plan/meals", { body }), e, deps)).status).toBe(200);
    const res = await handle(req("/v1/plan/meals", { body }), e, deps);
    expect(res.status).toBe(429);
    expect(res.headers.get("retry-after")).toBe("3600");
  });

  it("maps upstream failures without leaking their body", async () => {
    const err = Anthropic.APIError.generate(400, { error: { message: "secret detail" } }, "secret detail", new Headers());
    const { factory } = fakeClient(() => err);
    const res = await handle(req("/v1/plan/meals", { body }), await env(), { client: factory, now: Date.now });
    expect(res.status).toBe(502);
    expect(await res.text()).not.toContain("secret");
  });

  it("unknown paths are 404", async () => {
    const { factory } = fakeClient(() => new Response(""));
    expect((await handle(req("/v1/nope", { body }), await env(), { client: factory, now: Date.now })).status).toBe(404);
  });
});

describe("schemas", () => {
  it("strip annotations and keep the meal definition", () => {
    expect(MEAL_PLAN_SCHEMA).not.toHaveProperty("$schema");
    expect(MEAL_PLAN_SCHEMA).toHaveProperty("$defs.meal");
    expect(MEAL_ITEM_SCHEMA).toHaveProperty("properties.slot");
    expect(MEAL_ITEM_SCHEMA).toHaveProperty("additionalProperties", false);
  });

  it("limit workout exercise ids to the bundled library", () => {
    expect(EXERCISE_IDS.length).toBeGreaterThanOrEqual(100);
    expect(new Set(EXERCISE_IDS).size).toBe(EXERCISE_IDS.length);
    expect(WORKOUT_PLAN_SCHEMA).not.toHaveProperty("$schema");
    expect(WORKOUT_PLAN_SCHEMA).toHaveProperty("$defs.item.properties.exerciseId.enum", EXERCISE_IDS);
    expect(WORKOUT_ITEM_SCHEMA).toHaveProperty("properties.main");
    expect(WORKOUT_ITEM_SCHEMA).toHaveProperty("$defs.item.properties.exerciseId.enum", EXERCISE_IDS);
    expect(WORKOUT_ITEM_SCHEMA).toHaveProperty("additionalProperties", false);
  });
});
