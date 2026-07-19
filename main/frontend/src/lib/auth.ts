const ACCESS_TOKEN_KEY = "paperx.accessToken";
const REFRESH_TOKEN_KEY = "paperx.refreshToken";
export const AUTH_UNAUTHORIZED_EVENT = "paperx:unauthorized";

export type StorageLike = Pick<Storage, "getItem" | "setItem" | "removeItem">;

function resolveStorage(storage?: StorageLike): StorageLike | null {
  if (storage) {
    return storage;
  }

  if (typeof window === "undefined") {
    return null;
  }

  return window.localStorage;
}

export function getAccessToken(storage?: StorageLike): string | null {
  return resolveStorage(storage)?.getItem(ACCESS_TOKEN_KEY) ?? null;
}

export function setAccessToken(token: string, storage?: StorageLike): void {
  resolveStorage(storage)?.setItem(ACCESS_TOKEN_KEY, token);
}

export function getRefreshToken(storage?: StorageLike): string | null {
  return resolveStorage(storage)?.getItem(REFRESH_TOKEN_KEY) ?? null;
}

export function setRefreshToken(token: string, storage?: StorageLike): void {
  resolveStorage(storage)?.setItem(REFRESH_TOKEN_KEY, token);
}

export function clearAccessToken(storage?: StorageLike): void {
  const resolvedStorage = resolveStorage(storage);
  resolvedStorage?.removeItem(ACCESS_TOKEN_KEY);
  resolvedStorage?.removeItem(REFRESH_TOKEN_KEY);
}

function getAccessTokenExpiryMs(token: string): number | null {
  try {
    const payload = token.split(".")[1];
    if (!payload) {
      return null;
    }
    const normalizedPayload = payload.replace(/-/g, "+").replace(/_/g, "/");
    const paddedPayload = normalizedPayload.padEnd(normalizedPayload.length + ((4 - (normalizedPayload.length % 4)) % 4), "=");
    const body = JSON.parse(atob(paddedPayload)) as { exp?: number };
    return typeof body.exp === "number" ? body.exp * 1000 : null;
  } catch {
    return null;
  }
}

export function hasAccessToken(storage?: StorageLike): boolean {
  const token = getAccessToken(storage);
  if (!token) {
    return false;
  }

  const expiresAt = getAccessTokenExpiryMs(token);
  if (expiresAt === null) {
    return Boolean(getRefreshToken(storage));
  }

  return expiresAt > Date.now() || Boolean(getRefreshToken(storage));
}
