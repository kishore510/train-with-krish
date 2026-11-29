import Anthropic from "@anthropic-ai/sdk";
import { authorize } from "./auth";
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
  RATE_LIMIT: KVNamespace;
  LIMIT_PER_HOUR?: string;
  LIMIT_PER_DAY?: string;
}

export const MODEL = "claude-opus-5-5";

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

export async function handle(request: Request, env: Env, deps: Deps = defaultDeps): Promise<Response> {
  const { pathname } = new URL(request.url);

  const tokenHash = await authorize(request.headers.get("authorization"), env.USER_TOKEN_HASHES);
  if (!tokenHash) return error(401, "unauthorized", "Unknown or missing token. Check Settings → AI in the app.");

  if (pathname === "/v1/ping" && request.method === "GET") return json(200, { ok: true, model: MODEL });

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
    const upstream = await deps
      .client(env.ANTHROPIC_API_KEY)
      .beta.messages.create({
        model: MODEL,
        max_tokens: route.maxTokens,
        system: parsed.system,
        messages: parsed.messages,
        stream: true,
        output_config: { effort: "medium", format: { type: "json_schema", schema: route.schema } },
        // If a safety classifier declines, the API retries on a suitable model itself.
        betas: ["server-side-fallback-2026-07-01"],
        fallbacks: "default",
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

export default {
  fetch: (request: Request, env: Env) => handle(request, env),
} satisfies ExportedHandler<Env>;
