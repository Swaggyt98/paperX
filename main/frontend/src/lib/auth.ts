const ACCESS_TOKEN_KEY = "paperx.accessToken";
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

export function clearAccessToken(storage?: StorageLike): void {
  resolveStorage(storage)?.removeItem(ACCESS_TOKEN_KEY);
}

export function hasAccessToken(storage?: StorageLike): boolean {
  return Boolean(getAccessToken(storage));
}
