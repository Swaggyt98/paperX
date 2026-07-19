import { describe, expect, it } from "vitest";
import { clearAccessToken, getAccessToken, hasAccessToken, setAccessToken, setRefreshToken, type StorageLike } from "@/lib/auth";

const ACTIVE_ACCESS_TOKEN = [
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
  "eyJleHAiOjQxMDI0NDQ4MDB9",
  "signature",
].join(".");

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

    setAccessToken(ACTIVE_ACCESS_TOKEN, storage);

    expect(getAccessToken(storage)).toBe(ACTIVE_ACCESS_TOKEN);
    expect(hasAccessToken(storage)).toBe(true);

    clearAccessToken(storage);

    expect(getAccessToken(storage)).toBeNull();
    expect(hasAccessToken(storage)).toBe(false);
  });

  it("does not report an expired access token as authenticated", () => {
    const storage = createMemoryStorage();
    const expiredToken = [
      "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
      "eyJleHAiOjF9",
      "signature",
    ].join(".");

    setAccessToken(expiredToken, storage);

    expect(hasAccessToken(storage)).toBe(false);
  });

  it("keeps an expired access token session usable when a refresh token is available", () => {
    const storage = createMemoryStorage();
    const expiredToken = [
      "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
      "eyJleHAiOjF9",
      "signature",
    ].join(".");

    setAccessToken(expiredToken, storage);
    setRefreshToken("refresh-token", storage);

    expect(hasAccessToken(storage)).toBe(true);
  });
});
