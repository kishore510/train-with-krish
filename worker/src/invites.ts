/**
 * Invite codes: the owner makes a one-time code in the app and sends the link to a
 * friend; the friend's app swaps it for a place on the member list. No GitHub secret
 * to edit and no workflow to re-run, and each member can still be removed alone.
 *
 * Kept in the same KV namespace as the rate-limit counters. Only hashes are stored:
 *   invite:<sha256(code)>    metadata {label, createdAt, expiresAt}, expires with the invite
 *   member:<sha256(token)>   metadata {label, joinedAt}
 * Everything is in metadata so one list() call shows the lot.
 */
import { sha256Hex } from "./auth";

export const INVITE_TTL_SEC = 7 * 86400;
/** No 0/O or 1/I, so a code read out loud or typed by hand still works. */
const ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const CODE_CHARS = 12; // 60 bits: far beyond guessing, even without the per-IP limit
export const MAX_LABEL = 40;

export interface InviteMeta {
  label: string;
  createdAt: number;
  expiresAt: number;
}

export interface MemberMeta {
  label: string;
  joinedAt: number;
}

export function newCode(random: (bytes: Uint8Array) => Uint8Array = (b) => crypto.getRandomValues(b)): string {
  const bytes = random(new Uint8Array(CODE_CHARS));
  const chars = [...bytes].map((b) => ALPHABET[b % ALPHABET.length]).join("");
  return chars.match(/.{4}/g)!.join("-");
}

/** Upper case without spaces or dashes; null if it can't be a code. */
export function normalizeCode(input: string): string | null {
  const clean = input.toUpperCase().replace(/[\s-]/g, "");
  if (clean.length !== CODE_CHARS) return null;
  for (const c of clean) if (!ALPHABET.includes(c)) return null;
  return clean;
}

export function cleanLabel(label: unknown): string {
  const text = typeof label === "string" ? label.replace(/[\u0000-\u001f]/g, " ").trim() : "";
  return (text || "Friend").slice(0, MAX_LABEL);
}

export async function createInvite(kv: KVNamespace, label: string, nowMs: number): Promise<{ code: string; id: string; expiresAt: number }> {
  const code = newCode();
  const id = await sha256Hex(normalizeCode(code)!);
  const createdAt = Math.floor(nowMs / 1000);
  const meta: InviteMeta = { label, createdAt, expiresAt: createdAt + INVITE_TTL_SEC };
  await kv.put(`invite:${id}`, "1", { metadata: meta, expirationTtl: INVITE_TTL_SEC });
  return { code, id, expiresAt: meta.expiresAt };
}

/** Uses up [code] and adds [tokenHash] as a member. False if the code isn't a live invite. */
export async function redeem(kv: KVNamespace, code: string, tokenHash: string, nowMs: number): Promise<{ ok: boolean; label?: string }> {
  const normal = normalizeCode(code);
  if (!normal) return { ok: false };
  const key = `invite:${await sha256Hex(normal)}`;
  const found = await kv.getWithMetadata<InviteMeta>(key);
  const meta = found.metadata;
  const now = Math.floor(nowMs / 1000);
  if (found.value === null || !meta || meta.expiresAt <= now) return { ok: false };
  const member: MemberMeta = { label: meta.label, joinedAt: now };
  await kv.put(`member:${tokenHash}`, "1", { metadata: member });
  await kv.delete(key);
  return { ok: true, label: meta.label };
}

export async function isMember(kv: KVNamespace, tokenHash: string): Promise<boolean> {
  return (await kv.get(`member:${tokenHash}`)) !== null;
}

export async function listAll(kv: KVNamespace, nowMs: number) {
  const now = Math.floor(nowMs / 1000);
  const [invites, members] = await Promise.all([listPrefix<InviteMeta>(kv, "invite:"), listPrefix<MemberMeta>(kv, "member:")]);
  return {
    invites: invites.filter((i) => i.meta.expiresAt > now).map((i) => ({ id: i.id, ...i.meta })).sort((a, b) => b.createdAt - a.createdAt),
    members: members.map((m) => ({ id: m.id, ...m.meta })).sort((a, b) => b.joinedAt - a.joinedAt),
  };
}

async function listPrefix<T>(kv: KVNamespace, prefix: string): Promise<{ id: string; meta: T }[]> {
  const out: { id: string; meta: T }[] = [];
  let cursor: string | undefined;
  do {
    const page = await kv.list<T>({ prefix, cursor });
    for (const k of page.keys) if (k.metadata) out.push({ id: k.name.slice(prefix.length), meta: k.metadata });
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);
  return out;
}

const ID = /^[0-9a-f]{64}$/;

export async function cancelInvite(kv: KVNamespace, id: string): Promise<boolean> {
  if (!ID.test(id)) return false;
  await kv.delete(`invite:${id}`);
  return true;
}

export async function removeMember(kv: KVNamespace, id: string): Promise<boolean> {
  if (!ID.test(id)) return false;
  await kv.delete(`member:${id}`);
  return true;
}
