/** What the app sends: its own prompt, built from the profile's rules. The Worker
 *  chooses the model, the schema and the limits, so a token can't be used as a
 *  general-purpose Claude key. */
export interface PlanRequest {
  system: string;
  messages: { role: "user" | "assistant"; content: string }[];
}

export const MAX_SYSTEM_CHARS = 20_000;
export const MAX_TOTAL_CHARS = 200_000;
export const MAX_MESSAGES = 7;

export function parsePlanRequest(body: unknown): PlanRequest | string {
  if (typeof body !== "object" || body === null) return "body must be a JSON object";
  const { system, messages } = body as Record<string, unknown>;
  if (typeof system !== "string" || system.length === 0) return "system must be a non-empty string";
  if (system.length > MAX_SYSTEM_CHARS) return `system is longer than ${MAX_SYSTEM_CHARS} characters`;
  if (!Array.isArray(messages) || messages.length === 0) return "messages must be a non-empty array";
  if (messages.length > MAX_MESSAGES) return `at most ${MAX_MESSAGES} messages`;
  let total = system.length;
  const out: PlanRequest["messages"] = [];
  for (const [i, m] of messages.entries()) {
    if (typeof m !== "object" || m === null) return `messages[${i}] must be an object`;
    const { role, content } = m as Record<string, unknown>;
    const expected = i % 2 === 0 ? "user" : "assistant";
    if (role !== expected) return `messages[${i}].role must be "${expected}"`;
    if (typeof content !== "string" || content.length === 0) return `messages[${i}].content must be a non-empty string`;
    total += content.length;
    out.push({ role: expected, content });
  }
  if (out[out.length - 1]?.role !== "user") return "the last message must be from the user";
  if (total > MAX_TOTAL_CHARS) return `request is longer than ${MAX_TOTAL_CHARS} characters`;
  return { system, messages: out };
}
