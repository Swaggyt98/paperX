// @vitest-environment jsdom
if (typeof globalThis.ResizeObserver === "undefined") {
  globalThis.ResizeObserver = class ResizeObserver {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
}
// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { PaperGraphView } from "@/components/graph/PaperGraphView";

afterEach(cleanup);

it("renders the graph container", () => {
  render(
    <PaperGraphView
      nodes={[{ id: 1, label: "alice.pdf" }]}
      edges={[]}
      onNodeClick={vi.fn()}
    />
  );
  expect(screen.getByTestId("paper-graph-view")).toBeTruthy();
});
