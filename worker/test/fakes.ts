/** An in-memory stand-in for Workers KV: values, metadata, expiry, list and delete. */
export class MemoryKV {
  data = new Map<string, { value: string; metadata?: unknown; expiresAt?: number }>();
  now = () => Date.now();

  private live(key: string) {
    const e = this.data.get(key);
    if (e?.expiresAt !== undefined && e.expiresAt <= this.now()) {
      this.data.delete(key);
      return undefined;
    }
    return e;
  }

  async get(key: string): Promise<string | null> {
    return this.live(key)?.value ?? null;
  }

  async getWithMetadata<T>(key: string): Promise<{ value: string | null; metadata: T | null }> {
    const e = this.live(key);
    return { value: e?.value ?? null, metadata: (e?.metadata as T) ?? null };
  }

  async put(key: string, value: string, opts: { metadata?: unknown; expirationTtl?: number } = {}): Promise<void> {
    this.data.set(key, {
      value,
      metadata: opts.metadata,
      expiresAt: opts.expirationTtl ? this.now() + opts.expirationTtl * 1000 : undefined,
    });
  }

  async delete(key: string): Promise<void> {
    this.data.delete(key);
  }

  async list<T>({ prefix = "" }: { prefix?: string; cursor?: string } = {}) {
    const keys = [...this.data.keys()].filter((k) => k.startsWith(prefix) && this.live(k)).sort()
      .map((name) => ({ name, metadata: this.data.get(name)!.metadata as T }));
    return { keys, list_complete: true as const, cursor: undefined };
  }
}
