"use client";

import type { PageViewport as PDFPageViewport } from "pdfjs-dist";
import type { PdfLocation } from "@/types";

export type CitationHighlightLayerProps = {
  pageNumber: number;
  location: PdfLocation | null;
  viewport: Pick<PDFPageViewport, "convertToViewportPoint">;
  onFirstRect?: (element: HTMLDivElement | null) => void;
};

export function CitationHighlightLayer({
  pageNumber,
  location,
  viewport,
  onFirstRect,
}: CitationHighlightLayerProps) {
  if (!location || location.pageNo !== pageNumber) return null;

  return (
    <>
      {location.lineRects.map((rect, index) => {
        const [x0, y0, x1, y1] = rect;
        const [ax, ay] = viewport.convertToViewportPoint(x0, y0);
        const [bx, by] = viewport.convertToViewportPoint(x1, y1);
        const style = {
          position: "absolute" as const,
          left: Math.min(ax, bx),
          top: Math.min(ay, by),
          width: Math.abs(bx - ax),
          height: Math.abs(by - ay),
          pointerEvents: "none" as const,
          backgroundColor: "rgba(196, 132, 31, 0.24)",
        };

        return (
          <div
            key={`${rect.join("-")}-${index}`}
            aria-hidden="true"
            className="pdf-citation-highlight"
            data-testid="pdf-citation-highlight"
            ref={index === 0 ? onFirstRect : undefined}
            style={style}
          />
        );
      })}
    </>
  );
}
