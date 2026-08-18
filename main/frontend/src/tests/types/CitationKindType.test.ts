import { describe, expect, it } from "vitest";
import type { CitationKind } from "@/types";

describe("CitationKind", () => {
  it("accepts 4 kinds", () => {
    const k: CitationKind[] = ["PARAGRAPH", "TABLE", "FIGURE", "FORMULA"];
    expect(k).toHaveLength(4);
  });
});
