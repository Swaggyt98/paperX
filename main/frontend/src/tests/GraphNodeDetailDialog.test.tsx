// @vitest-environment jsdom
if (typeof globalThis.ResizeObserver === "undefined") {
  globalThis.ResizeObserver = class ResizeObserver {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
}

import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { GraphNodeDetailDialog } from "@/components/graph/GraphNodeDetailDialog";

afterEach(cleanup);
afterEach(() => {
  vi.restoreAllMocks();
});

it("renders nothing when nodeId is null", () => {
  const { container } = render(
    <GraphNodeDetailDialog nodeId={null} kbId="3001" onClose={() => {}} onPaperClick={() => {}} />
  );
  expect(container.querySelector('[data-testid="graph-node-detail-dialog"]')).toBeNull();
});

it("loads and shows node detail when nodeId is provided", async () => {
  const fetchMock = vi.fn(async () => ({
    ok: true,
    json: async () => ({
      id: 42,
      kbId: 3001,
      nodeType: "METHOD",
      label: "transformer",
      paperId: null,
      propertiesJson: '{"paperIds":[1,2]}',
      relatedPapers: [
        { paperId: 1, label: "p1.pdf", edgeType: "USES_METHOD", weight: 1 },
        { paperId: 2, label: "p2.pdf", edgeType: "USES_METHOD", weight: 1 },
      ],
      relatedParagraphs: [],
    }),
  }));
  globalThis.fetch = fetchMock as unknown as typeof fetch;

  render(
    <GraphNodeDetailDialog nodeId={42} kbId="3001" onClose={() => {}} onPaperClick={() => {}} />
  );

  expect(screen.getByTestId("graph-node-detail-dialog")).toBeTruthy();
  await waitFor(() => expect(screen.getByText(/transformer/)).toBeTruthy());
  expect(screen.getAllByText(/METHOD/).length).toBeGreaterThan(0);
  expect(fetchMock).toHaveBeenCalledWith("/api/v1/graphs/nodes/42", expect.any(Object));
});

it("invokes onPaperClick when related paper link is clicked", async () => {
  const fetchMock = vi.fn(async () => ({
    ok: true,
    json: async () => ({
      id: 42,
      kbId: 3001,
      nodeType: "METHOD",
      label: "transformer",
      paperId: null,
      propertiesJson: null,
      relatedPapers: [{ paperId: 7, label: "p7.pdf", edgeType: "USES_METHOD", weight: 1 }],
      relatedParagraphs: [],
    }),
  }));
  globalThis.fetch = fetchMock as unknown as typeof fetch;

  const onPaperClick = vi.fn();
  render(
    <GraphNodeDetailDialog nodeId={42} kbId="3001" onClose={() => {}} onPaperClick={onPaperClick} />
  );

  await waitFor(() => expect(screen.getByText(/p7.pdf/)).toBeTruthy());
  const link = screen.getByText(/p7.pdf/).closest("a") as HTMLElement;
  link.click();
  expect(onPaperClick).toHaveBeenCalledWith(7);
});

it("renders duplicate relationship rows without duplicate key warnings", async () => {
  const consoleError = vi.spyOn(console, "error").mockImplementation(() => {});
  const fetchMock = vi.fn(async () => ({
    ok: true,
    json: async () => ({
      id: 42,
      kbId: 3001,
      nodeType: "PAPER",
      label: "source.pdf",
      paperId: 4149,
      propertiesJson: null,
      relatedPapers: [
        { paperId: 4149, label: "source.pdf", edgeType: "SHARES_DATASET", weight: 1 },
        { paperId: 4149, label: "source.pdf", edgeType: "SHARES_DATASET", weight: 2 },
      ],
      relatedParagraphs: [],
    }),
  }));
  globalThis.fetch = fetchMock as unknown as typeof fetch;

  render(
    <GraphNodeDetailDialog nodeId={42} kbId="3001" onClose={() => {}} onPaperClick={() => {}} />
  );

  await waitFor(() => expect(screen.getAllByRole("link", { name: /source.pdf/ })).toHaveLength(2));
  expect(consoleError.mock.calls.flat().join(" ")).not.toContain("same key");
});
