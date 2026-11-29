import Anthropic from "@anthropic-ai/sdk";
import { authorize, parseHashes, sha256Hex, tokenFrom } from "./auth";
import { cancelInvite, cleanLabel, createInvite, isMember, listAll, normalizeCode, redeem, removeMember } from "./invites";
import { joinPage } from "./join";
import { takeRequest } from "./ratelimit";
import { parsePlanRequest } from "./request";
import {
  CHECK_IN_SCHEMA,
  MEAL_ITEM_SCHEMA,
  MEAL_PLAN_SCHEMA,
  NUTRITIONIST_DISHES_SCHEMA,
  NUTRITIONIST_IMPORT_SCHEMA,
  NUTRITIONIST_SECTIONS_SCHEMA,
  WORKOUT_ITEM_SCHEMA,
  WORKOUT_PLAN_SCHEMA,
} from "./schemas";

export interface Env {
  ANTHROPIC_API_KEY: string;
  USER_TOKEN_HASHES: string;
  /** Token hashes of phones that may make invites and remove members. Optional. */
  ADMIN_TOKEN_HASHES?: string;
  RATE_LIMIT: KVNamespace;
  LIMIT_PER_HOUR?: string;
  LIMIT_PER_DAY?: string;
  /** One of MODELS; anything else falls back to DEFAULT_MODEL. */
  AI_MODEL?: string;
}

/**
 * Models the proxy may use, cheapest first. The default is Haiku: plans are checked in
 * code and retried, so a cheaper model costs a retry now and then, not a bad plan.
 * Set AI_MODEL (wrangler.toml [vars], or the AI_MODEL repository variable) to change it.
 */
export const MODELS = ["claude-haiku-5-5", "claude-sonnet-5-5", "claude-opus-5-5"] as const;
export const DEFAULT_MODEL = "claude-haiku-5-5";

/** Opus and Sonnet can hand a declined request to another model; Haiku can't. */
const SERVER_FALLBACK = new Set<string>(["claude-sonnet-5-5", "claude-opus-5-5"]);

export function modelFor(env: Env): string {
  const wanted = env.AI_MODEL?.trim();
  return wanted && (MODELS as readonly string[]).includes(wanted) ? wanted : DEFAULT_MODEL;
}

interface Route {
  schema: Record<string, unknown>;
  maxTokens: number;
}

/** Endpoints that reach Claude. */
export const ROUTES: Record<string, Route> = {
  "/v1/plan/meals": { schema: MEAL_PLAN_SCHEMA, maxTokens: 64_000 },
  "/v1/plan/meal-item": { schema: MEAL_ITEM_SCHEMA, maxTokens: 16_000 },
  "/v1/plan/nutritionist-sections": { schema: NUTRITIONIST_SECTIONS_SCHEMA, maxTokens: 16_000 },
  "/v1/plan/nutritionist-dishes": { schema: NUTRITIONIST_DISHES_SCHEMA, maxTokens: 32_000 },
  "/v1/plan/nutritionist-import": { schema: NUTRITIONIST_IMPORT_SCHEMA, maxTokens: 32_000 },
  "/v1/plan/workout": { schema: WORKOUT_PLAN_SCHEMA, maxTokens: 32_000 },
  "/v1/plan/workout-item": { schema: WORKOUT_ITEM_SCHEMA, maxTokens: 16_000 },
  "/v1/checkin": { schema: CHECK_IN_SCHEMA, maxTokens: 8_000 },
};

/** The parts of the SDK client the handler uses, so tests can swap in a fake. */
export type ClientFactory = (apiKey: string) => Pick<Anthropic, "beta">;

export interface Deps {
  client: ClientFactory;
  now: () => number;
}

const defaultDeps: Deps = {
  client: (apiKey) => new Anthropic({ apiKey, maxRetries: 1 }),
  now: () => Date.now(),
};

function json(status: number, body: unknown, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json", ...headers } });
}

function error(status: number, code: string, message: string, headers: Record<string, string> = {}): Response {
  return json(status, { error: { code, message } }, headers);
}

/** Guessing invite codes is hopeless (60 bits), but cap tries per address anyway. */
const REDEEM_LIMITS = { perHour: 10, perDay: 30 };

export async function handle(request: Request, env: Env, deps: Deps = defaultDeps): Promise<Response> {
  const url = new URL(request.url);
  const { pathname } = url;

  // The link a friend is sent: a page saying what to do with it. Never says whether the code is live.
  const join = /^\/join\/([A-Za-z0-9-]{1,40})$/.exec(pathname);
  if (join && request.method === "GET") {
    return new Response(joinPage(url.toString(), normalizeCode(join[1]!) !== null), {
      headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "referrer-policy": "no-referrer" },
    });
  }

  if (pathname === "/v1/redeem" && request.method === "POST") return redeemInvite(request, env, deps);

  const tokenHash = await authorize(request.headers.get("authorization"), env.USER_TOKEN_HASHES, (h) => isMember(env.RATE_LIMIT, h));
  if (!tokenHash) return error(401, "unauthorized", "Unknown or missing token. Check Settings → AI in the app.");
  const admin = parseHashes(env.ADMIN_TOKEN_HASHES).includes(tokenHash);

  if (pathname === "/v1/ping" && request.method === "GET") return json(200, { ok: true, model: modelFor(env), admin });

  if (pathname.startsWith("/v1/admin/")) {
    if (!admin) return error(403, "forbidden", "Only the proxy's owner can manage invites.");
    return adminRoute(request, pathname, url.origin, env, deps);
  }

  const route = ROUTES[pathname];
  if (!route) return error(404, "not_found", `No endpoint ${pathname}`);
  if (request.method !== "POST") return error(405, "method_not_allowed", "Use POST");

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return error(400, "bad_request", "Body is not valid JSON");
  }
  const parsed = parsePlanRequest(body);
  if (typeof parsed === "string") return error(400, "bad_request", parsed);

  const limits = { perHour: Number(env.LIMIT_PER_HOUR ?? 30), perDay: Number(env.LIMIT_PER_DAY ?? 150) };
  const rate = await takeRequest(env.RATE_LIMIT, tokenHash, limits, deps.now());
  if (!rate.ok) {
    return error(429, "rate_limited", `Plan limit reached. Try again in ${Math.ceil(rate.retryAfterSec / 60)} min.`, {
      "retry-after": String(rate.retryAfterSec),
    });
  }

  try {
    // Streamed, so a week-long plan never hits an HTTP timeout. The raw event stream
    // goes straight back to the app (no parsing here, so almost no Worker CPU).
    const model = modelFor(env);
    const fallback = SERVER_FALLBACK.has(model);
    const upstream = await deps
      .client(env.ANTHROPIC_API_KEY)
      .beta.messages.create({
        model,
        max_tokens: route.maxTokens,
        system: parsed.system,
        messages: parsed.messages,
        stream: true,
        output_config: { effort: "medium", format: { type: "json_schema", schema: route.schema } },
        // If a safety classifier declines, the API retries on a suitable model itself
        // (Opus and Sonnet only).
        ...(fallback ? { betas: ["server-side-fallback-2026-07-01"], fallbacks: "default" as const } : {}),
      })
      .asResponse();
    return new Response(upstream.body, {
      status: 200,
      headers: {
        "content-type": "text/event-stream",
        "cache-control": "no-store",
        "x-ratelimit-remaining-hour": String(rate.remainingHour),
      },
    });
  } catch (e) {
    if (e instanceof Anthropic.RateLimitError) {
      return error(503, "upstream_busy", "Claude is busy right now. Try again in a minute.", {
        "retry-after": e.headers?.get("retry-after") ?? "60",
      });
    }
    if (e instanceof Anthropic.APIConnectionError) return error(502, "upstream_unreachable", "Couldn't reach Claude.");
    if (e instanceof Anthropic.APIError) {
      // Never echo the upstream body: it can mention account details.
      return error(502, "upstream_error", `Claude returned an error (HTTP ${e.status ?? "?"}).`);
    }
    return error(500, "internal", "Unexpected proxy error");
  }
}

async function redeemInvite(request: Request, env: Env, deps: Deps): Promise<Response> {
  const token = tokenFrom(request.headers.get("authorization"));
  if (!token) return error(400, "bad_request", "Send this phone's token as a Bearer header.");
  const ip = request.headers.get("cf-connecting-ip") ?? "unknown";
  const rate = await takeRequest(env.RATE_LIMIT, `redeem${await sha256Hex(ip)}`, REDEEM_LIMITS, deps.now());
  if (!rate.ok) return error(429, "rate_limited", "Too many tries. Wait a while and try again.", { "retry-after": String(rate.retryAfterSec) });
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return error(400, "bad_request", "Body is not valid JSON");
  }
  const code = (body as { code?: unknown } | null)?.code;
  if (typeof code !== "string") return error(400, "bad_request", "code must be a string");
  const result = await redeem(env.RATE_LIMIT, code, await sha256Hex(token), deps.now());
  if (!result.ok) return error(404, "invite_not_found", "This invite has been used or has expired. Ask for a new one.");
  return json(200, { ok: true, label: result.label });
}

async function adminRoute(request: Request, pathname: string, origin: string, env: Env, deps: Deps): Promise<Response> {
  const kv = env.RATE_LIMIT;
  if (pathname === "/v1/admin/invites" && request.method === "GET") return json(200, await listAll(kv, deps.now()));
  if (pathname === "/v1/admin/invites" && request.method === "POST") {
    const body = (await request.json().catch(() => null)) as { label?: unknown } | null;
    const invite = await createInvite(kv, cleanLabel(body?.label), deps.now());
    return json(200, { ...invite, link: `${origin}/join/${invite.code}` });
  }
  const one = /^\/v1\/admin\/(invites|members)\/([0-9a-f]{64})$/.exec(pathname);
  if (one && request.method === "DELETE") {
    const done = one[1] === "invites" ? await cancelInvite(kv, one[2]!) : await removeMember(kv, one[2]!);
    return done ? json(200, { ok: true }) : error(400, "bad_request", "Unknown id");
  }
  return error(404, "not_found", `No endpoint ${pathname}`);
}

export default {
  fetch: (request: Request, env: Env) => handle(request, env),
} satisfies ExportedHandler<Env>;
