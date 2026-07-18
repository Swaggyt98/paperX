import { describe, expect, it } from "vitest";
import { clearAccessToken, getAccessToken, hasAccessToken, setAccessToken, type StorageLike } from "@/lib/auth";

function createMemoryStorage(): StorageLike {
  const values = new Map<string, string>();

  return {
    getItem(key: string) {
      return values.get(key) ?? null;
    },
    setItem(key: string, value: string) {
      values.set(key, value);
    },
    removeItem(key: string) {
      values.delete(key);
    },
  };
}

describe("auth token storage", () => {
  it("stores, reads, reports, and clears the access token", () => {
    const storage = createMemoryStorage();

    expect(getAccessToken(storage)).toBeNull();
    expect(hasAccessToken(storage)).toBe(false);

    setAccessToken("token-123", storage);

    expect(getAccessToken(storage)).toBe("token-123");
    expect(hasAccessToken(storage)).toBe(true);

    clearAccessToken(storage);

    expect(getAccessToken(storage)).toBeNull();
    expect(hasAccessToken(storage)).toBe(false);
  });
});
