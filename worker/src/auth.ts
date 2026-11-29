/** Bearer-token auth. The Worker never sees a token in plain text at rest: the
 *  secret USER_TOKEN_HASHES holds only SHA-256 hex hashes, comma-separated, one per
 *  phone. The app creates its token on the phone and shows the hash to paste here. */

export async function sha256Hex(text: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function parseHashes(csv: string | undefined): string[] {
  return (csv ?? "")
    .split(/[\s,]+/)
    .map((h) => h.trim().toLowerCase())
    .filter((h) => /^[0-9a-f]{64}$/.test(h));
}

/** Compares every hash in full so timing doesn't reveal how close a guess was. */
function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/** The token from a `Bearer` header, or null when it's missing or malformed. */
export function tokenFrom(header: string | null): string | null {
  return /^Bearer ([A-Za-z0-9_-]{32,128})$/.exec(header ?? "")?.[1] ?? null;
}

/**
 * Returns the caller's token hash, or null when the header is missing or unknown.
 * A token is known when its hash is in the secret list or, for phones that joined
 * with an invite, when [isMember] finds it.
 */
export async function authorize(
  header: string | null,
  hashesCsv: string | undefined,
  isMember: (hash: string) => Promise<boolean> = async () => false,
): Promise<string | null> {
  const token = tokenFrom(header);
  if (!token) return null;
  const hash = await sha256Hex(token);
  let found = false;
  for (const known of parseHashes(hashesCsv)) found = timingSafeEqual(hash, known) || found;
  if (found) return hash;
  return (await isMember(hash)) ? hash : null;
}
