// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { apiClient } from "@/lib/api";
import { HighlightedPdfPage } from "@/components/paper/HighlightedPdfPage";

beforeAll(() => {
  if (typeof (URL as unknown as { createObjectURL?: unknown }).createObjectURL !== "function") {
    (URL as unknown as { createObjectURL: (blob: Blob) => string }).createObjectURL = () => "blob:polyfill";
  }
  if (typeof (URL as unknown as { revokeObjectURL?: unknown }).revokeObjectURL !== "function") {
    (URL as unknown as { revokeObjectURL: (url: string) => void }).revokeObjectURL = () => undefined;
  }
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("HighlightedPdfPage", () => {
  it("requests the rendered page and renders an image", async () => {
    const blob = new Blob([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], { type: "image/png" });
    vi.spyOn(apiClient, "getPaperPageRender").mockResolvedValueOnce(blob);
    vi.spyOn(URL, "createObjectURL").mockReturnValueOnce("blob:test-page");

    render(
      <HighlightedPdfPage
        paperId={4001}
        pageNumber={3}
        bboxes={[{ pageNo: 3, bbox: [100, 200, 300, 400] }]}
      />,
    );

    await waitFor(() => expect(screen.getByAltText("第 3 页 PDF 渲染")).toBeTruthy());
    expect(apiClient.getPaperPageRender).toHaveBeenCalledWith(4001, 3, 1200);
  });

  it("filters highlights to the current page only", async () => {
    const blob = new Blob([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], { type: "image/png" });
    vi.spyOn(apiClient, "getPaperPageRender").mockResolvedValueOnce(blob);
    vi.spyOn(URL, "createObjectURL").mockReturnValueOnce("blob:test-page-2");

    render(
      <HighlightedPdfPage
        paperId={4001}
        pageNumber={2}
        bboxes={[{ pageNo: 3, bbox: [100, 200, 300, 400] }]}
      />,
    );

    await waitFor(() => expect(screen.getByAltText("第 2 页 PDF 渲染")).toBeTruthy());
    expect(screen.queryByTestId("pdf-highlight")).toBeNull();
  });
});
