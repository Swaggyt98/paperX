// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { CitationHighlightLayer } from "@/components/paper/pdf/CitationHighlightLayer";
import type { PdfLocation } from "@/types";

const location: PdfLocation = {
  pageNo: 3,
  pageBox: [50, 60, 651, 899],
  pageWidth: 601,
  pageHeight: 839,
  sourceRotation: 0,
  lineRects: [[72, 650, 300, 664], [72, 632, 250, 646]],
};

afterEach(cleanup);

describe("CitationHighlightLayer", () => {
  it("renders every line using normalized viewport rectangles", () => {
    const viewport = {
      convertToViewportPoint: vi
        .fn()
        .mockReturnValueOnce([300, 114])
        .mockReturnValueOnce([72, 100])
        .mockReturnValueOnce([250, 132])
        .mockReturnValueOnce([72, 118]),
    };

    render(<CitationHighlightLayer pageNumber={3} location={location} viewport={viewport} />);

    const highlights = screen.getAllByTestId("pdf-citation-highlight");
    expect(highlights).toHaveLength(2);
    expect(highlights[0]).toHaveClass("pdf-citation-highlight");
    expect(highlights[0]).toHaveStyle({ left: "72px", top: "100px", width: "228px", height: "14px" });
    expect(highlights[1]).toHaveStyle({ left: "72px", top: "118px", width: "178px", height: "14px" });
    expect(viewport.convertToViewportPoint).toHaveBeenNthCalledWith(1, 72, 650);
    expect(viewport.convertToViewportPoint).toHaveBeenNthCalledWith(2, 300, 664);
  });

  it("does not render a citation location on another page", () => {
    const viewport = { convertToViewportPoint: vi.fn() };

    render(<CitationHighlightLayer pageNumber={2} location={location} viewport={viewport} />);

    expect(screen.queryByTestId("pdf-citation-highlight")).toBeNull();
    expect(viewport.convertToViewportPoint).not.toHaveBeenCalled();
  });

  it("exposes the first highlight rectangle for citation scrolling", () => {
    const onFirstRect = vi.fn();
    const viewport = { convertToViewportPoint: vi.fn().mockReturnValue([72, 100]) };

    render(<CitationHighlightLayer pageNumber={3} location={location} viewport={viewport} onFirstRect={onFirstRect} />);

    expect(onFirstRect).toHaveBeenCalledWith(screen.getAllByTestId("pdf-citation-highlight")[0]);
  });
});
