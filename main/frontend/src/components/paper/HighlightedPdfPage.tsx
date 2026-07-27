import { useEffect, useMemo, useRef, useState } from "react";
import type { Id } from "@/types";
import { apiClient } from "@/lib/api";

const PAGE_WIDTH_PT = 612;
const PAGE_HEIGHT_PT = 792;
const DEFAULT_WIDTH_PX = 1200;

type BboxHighlight = {
  pageNo: number;
  bbox: number[];
};

type HighlightedPdfPageProps = {
  paperId: Id;
  pageNumber: number;
  bboxes: BboxHighlight[];
  width?: number;
  className?: string;
};

type HighlightStyle = {
  leftPct: number;
  topPct: number;
  widthPct: number;
  heightPct: number;
};

function normaliseBbox(bbox: number[]): HighlightStyle | null {
  if (!bbox || bbox.length !== 4) return null;
  const [x0, y0, x1, y1] = bbox;
  if (x1 <= x0 || y1 <= y0) return null;
  const leftPct = (x0 / PAGE_WIDTH_PT) * 100;
  const widthPct = ((x1 - x0) / PAGE_WIDTH_PT) * 100;
  const topPct = ((PAGE_HEIGHT_PT - y1) / PAGE_HEIGHT_PT) * 100;
  const heightPct = ((y1 - y0) / PAGE_HEIGHT_PT) * 100;
  return { leftPct, topPct, widthPct, heightPct };
}

export function HighlightedPdfPage({
  paperId,
  pageNumber,
  bboxes,
  width = DEFAULT_WIDTH_PX,
  className,
}: HighlightedPdfPageProps) {
  const [objectUrl, setObjectUrl] = useState<string | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const previousUrl = useRef<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setErrorCode(null);
    apiClient
      .getPaperPageRender(paperId, pageNumber, width)
      .then((blob) => {
        if (cancelled) return;
        const nextUrl = URL.createObjectURL(blob);
        previousUrl.current = nextUrl;
        setObjectUrl(nextUrl);
        setLoading(false);
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        const code =
          typeof error === "object" && error && "code" in error
            ? String((error as { code?: unknown }).code ?? "PDF_PAGE_RENDER_FAILED")
            : "PDF_PAGE_RENDER_FAILED";
        setErrorCode(code);
        setLoading(false);
      });
    return () => {
      cancelled = true;
      if (previousUrl.current) {
        URL.revokeObjectURL(previousUrl.current);
        previousUrl.current = null;
      }
    };
  }, [paperId, pageNumber, width]);

  const highlights = useMemo(
    () =>
      bboxes
        .filter((entry) => entry.pageNo === pageNumber)
        .map((entry) => normaliseBbox(entry.bbox))
        .filter((value): value is HighlightStyle => value !== null),
    [bboxes, pageNumber],
  );

  return (
    <div
      className={className ? `highlighted-pdf-page ${className}` : "highlighted-pdf-page"}
      data-paper-id={paperId}
      data-page-number={pageNumber}
    >
      {loading ? <p data-testid="highlighted-pdf-loading">正在加载 PDF 渲染…</p> : null}
      {errorCode ? (
        <p className="error-text" role="alert" data-testid="highlighted-pdf-error">
          引用高亮加载失败：{errorCode}
        </p>
      ) : null}
      {objectUrl ? (
        <div className="highlighted-pdf-canvas" data-testid="highlighted-pdf-canvas">
          <img
            src={objectUrl}
            alt={`第 ${pageNumber} 页 PDF 渲染`}
            className="highlighted-pdf-image"
            draggable={false}
          />
          {highlights.map((highlight, index) => (
            <div
              key={index}
              data-testid="pdf-highlight"
              data-citation-index={index}
              className="highlighted-pdf-rect"
              style={{
                left: `${highlight.leftPct}%`,
                top: `${highlight.topPct}%`,
                width: `${highlight.widthPct}%`,
                height: `${highlight.heightPct}%`,
              }}
            />
          ))}
        </div>
      ) : null}
    </div>
  );
}