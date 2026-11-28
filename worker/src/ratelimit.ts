/** Fixed-window limits per token, kept in Workers KV. KV is eventually consistent,
 *  so a burst can slip a request or two past the limit; that's fine for a budget
 *  guard on two phones. */

export interface Limits {
  perHour: number;
  perDay: number;
}

export interface RateResult {
  ok: boolean;
  /** Seconds until the window that blocked the request resets. */
  retryAfterSec: number;
  remainingHour: number;
}

const HOUR = 3600;
const DAY = 86400;

export async function takeRequest(kv: KVNamespace, tokenHash: string, limits: Limits, nowMs: number): Promise<RateResult> {
  const now = Math.floor(nowMs / 1000);
  const who = tokenHash.slice(0, 16);
  const hourWindow = Math.floor(now / HOUR);
  const dayWindow = Math.floor(now / DAY);
  const hourKey = `rl:h:${who}:${hourWindow}`;
  const dayKey = `rl:d:${who}:${dayWindow}`;
  const [hourCount, dayCount] = await Promise.all([kv.get(hourKey), kv.get(dayKey)]).then((v) => v.map((x) => Number(x ?? 0)));
  const h = hourCount ?? 0;
  const d = dayCount ?? 0;
  if (d >= limits.perDay) return { ok: false, retryAfterSec: (dayWindow + 1) * DAY - now, remainingHour: 0 };
  if (h >= limits.perHour) return { ok: false, retryAfterSec: (hourWindow + 1) * HOUR - now, remainingHour: 0 };
  // KV needs a TTL of at least 60 s.
  await Promise.all([
    kv.put(hourKey, String(h + 1), { expirationTtl: HOUR + 60 }),
    kv.put(dayKey, String(d + 1), { expirationTtl: DAY + 60 }),
  ]);
  return { ok: true, retryAfterSec: 0, remainingHour: limits.perHour - h - 1 };
}
