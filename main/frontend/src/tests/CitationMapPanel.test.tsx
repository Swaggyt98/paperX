// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { CitationMapPanel } from "@/components/citation/CitationMapPanel";

afterEach(cleanup);

describe("CitationMapPanel", () => {
  it("renders a placeholder for citations without bbox", () => {
    render(
      <CitationMapPanel
        citations={[{ paperTitle: "attention.pdf", pageNo: 3, bbox: null }]}
      />,
    );
    expect(screen.getByTestId("citation-map")).toBeTruthy();
    expect(screen.getByTestId("citation-map-no-bbox")).toBeTruthy();
    expect(screen.queryByTestId("citation-map-frame-0")).toBeNull();
  });

  it("draws a rectangle using normalised bbox coordinates", () => {
    render(
      <CitationMapPanel
        citations={[
          { paperTitle: "attention.pdf", pageNo: 3, bbox: [100, 200, 300, 400] },
        ]}
      />,
    );
    const frame = screen.getByTestId("citation-map-frame-0");
    const rect = screen.getByTestId("citation-map-rect-0");
    expect(frame.getAttribute("style") ?? "").toContain("width: 200px");
    expect(frame.getAttribute("style") ?? "").toContain("height: 260px");
    const style = rect.getAttribute("style") ?? "";
    expect(style).toContain("left:");
    expect(style).toContain("top:");
    expect(style).toContain("width:");
    expect(style).toContain("height:");
  });
});