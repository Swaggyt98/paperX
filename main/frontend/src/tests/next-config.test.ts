import { describe, expect, it } from "vitest";

import nextConfig from "../../next.config";

describe("Next.js API proxy", () => {
  it("waits longer than the Backend AI timeout", () => {
    expect(nextConfig.experimental?.proxyTimeout).toBeGreaterThan(190_000);
  });
});
