"use client";

import { useCallback, useEffect, useMemo, useReducer, useRef, useState } from "react";
import type { CSSProperties } from "react";
import type { PDFDocumentLoadingTask, PDFDocumentProxy, PDFPageProxy } from "pdfjs-dist";
import { PdfPageView } from "@/components/paper/pdf/PdfPageView";
import { PdfToolbar } from "@/components/paper/pdf/PdfToolbar";
import { apiClient } from "@/lib/api";
import { loadPdfJs } from "@/lib/pdfjs";
import type { Id, PdfLocation } from "@/types";

const MIN_SCALE = 0.5;
const MAX_SCALE = 2;
const HORIZONTAL_PADDING = 48;

type PageMetadata = {
  pageNumber: number;
  intrinsicRotation: number;
  width: number;
  height: number;
  page: PDFPageProxy;
};

type LoadedDocument = {
  document: PDFDocumentProxy;
  pages: PageMetadata[];
};

export type PdfDocumentViewerProps = {
  paperId: Id;
  filename: string;
  targetPageNo?: number | null;
  citationLocation?: PdfLocation | null;
};

function normalizeRotation(rotation: number) {
  return ((rotation % 360) + 360) % 360;
}

function clampScale(scale: number) {
  return Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale));
}

function sameSet(left: Set<number>, right: Set<number>) {
  return left.size === right.size && [...left].every((value) => right.has(value));
}

export function PdfDocumentViewer({
  paperId,
  filename,
  targetPageNo,
  citationLocation = null,
}: PdfDocumentViewerProps) {
  const scrollRef = useRef<HTMLDivElement>(null);
  const pageSlotsRef = useRef(new Map<number, HTMLDivElement>());
  const containerWidthRef = useRef(0);
  const fitFrameRef = useRef<number | null>(null);
  const fitWidthRef = useRef(false);
  const jumpKeyRef = useRef<string | null>(null);
  const [loaded, setLoaded] = useState<LoadedDocument | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [retryGeneration, retry] = useReducer((value) => value + 1, 0);
  const [visiblePages, setVisiblePages] = useState(() => new Set([1]));
  const [forcedPage, setForcedPage] = useState<number | null>(null);
  const [currentPage, setCurrentPage] = useState(1);
  const [scale, setScale] = useState(1);
  const [userRotation, setUserRotation] = useState(0);
  const [exactPositionUnavailable, setExactPositionUnavailable] = useState(false);

  useEffect(() => {
    let disposed = false;
    let loadingTask: PDFDocumentLoadingTask | null = null;
    let document: PDFDocumentProxy | null = null;

    setLoaded(null);
    setLoading(true);
    setLoadError(false);
    setVisiblePages(new Set([1]));
    setForcedPage(null);
    setCurrentPage(1);
    setScale(1);
    setUserRotation(0);
    setExactPositionUnavailable(false);
    fitWidthRef.current = false;
    jumpKeyRef.current = null;

    const load = async () => {
      try {
        const pdfjs = await loadPdfJs();
        if (disposed) return;
        loadingTask = pdfjs.getDocument(apiClient.getPaperPdfSource(paperId));
        document = await loadingTask.promise;
        const pages = await Promise.all(
          Array.from({ length: document.numPages }, async (_, index) => {
            const page = await document!.getPage(index + 1);
            const viewport = page.getViewport({ scale: 1, rotation: page.rotate });
            return {
              pageNumber: index + 1,
              intrinsicRotation: page.rotate,
              width: viewport.width,
              height: viewport.height,
              page,
            };
          }),
        );
        if (!disposed) setLoaded({ document, pages });
      } catch {
        if (!disposed) setLoadError(true);
      } finally {
        if (!disposed) setLoading(false);
      }
    };
    void load();

    return () => {
      disposed = true;
      if (loadingTask) void loadingTask.destroy();
    };
  }, [paperId, retryGeneration]);

  const pageLayouts = useMemo(() => loaded?.pages.map((metadata) => {
    const rotation = normalizeRotation(metadata.intrinsicRotation + userRotation);
    const viewport = metadata.page.getViewport({ scale: 1, rotation });
    return { ...metadata, rotation, width: viewport.width, height: viewport.height };
  }) ?? [], [loaded, userRotation]);

  const activePages = useMemo(() => {
    const active = new Set<number>();
    for (const pageNumber of visiblePages) {
      if (pageNumber > 1) active.add(pageNumber - 1);
      active.add(pageNumber);
      if (pageNumber < pageLayouts.length) active.add(pageNumber + 1);
    }
    if (forcedPage !== null) active.add(forcedPage);
    return active;
  }, [forcedPage, pageLayouts.length, visiblePages]);

  const scheduleFitWidth = useCallback(() => {
    if (fitFrameRef.current !== null) cancelAnimationFrame(fitFrameRef.current);
    fitFrameRef.current = requestAnimationFrame(() => {
      fitFrameRef.current = null;
      const page = pageLayouts[currentPage - 1] ?? pageLayouts[0];
      if (!page || containerWidthRef.current <= HORIZONTAL_PADDING) return;
      setScale(clampScale((containerWidthRef.current - HORIZONTAL_PADDING) / page.width));
    });
  }, [currentPage, pageLayouts]);

  useEffect(() => {
    const container = scrollRef.current;
    if (!container) return;
    const observer = new ResizeObserver((entries) => {
      containerWidthRef.current = entries[0]?.contentRect.width ?? container.clientWidth;
      if (fitWidthRef.current) scheduleFitWidth();
    });
    observer.observe(container);
    containerWidthRef.current = container.clientWidth;
    return () => observer.disconnect();
  }, [scheduleFitWidth]);

  useEffect(() => {
    if (fitWidthRef.current) scheduleFitWidth();
  }, [scheduleFitWidth, userRotation]);

  useEffect(() => () => {
    if (fitFrameRef.current !== null) cancelAnimationFrame(fitFrameRef.current);
  }, []);

  useEffect(() => {
    const root = scrollRef.current;
    if (!root || pageLayouts.length === 0) return;
    const ratios = new Map<number, number>();
    const observer = new IntersectionObserver((entries) => {
      for (const entry of entries) {
        const pageNumber = Number((entry.target as HTMLElement).dataset.pageNumber);
        if (entry.isIntersecting) ratios.set(pageNumber, entry.intersectionRatio);
        else ratios.delete(pageNumber);
      }
      const nextVisible = new Set(ratios.keys());
      setVisiblePages((previous) => sameSet(previous, nextVisible) ? previous : nextVisible);
      setForcedPage((previous) => previous !== null && nextVisible.has(previous) ? null : previous);
      let nextCurrent: number | null = null;
      let largestRatio = -1;
      for (const [pageNumber, ratio] of ratios) {
        if (ratio > largestRatio) {
          nextCurrent = pageNumber;
          largestRatio = ratio;
        }
      }
      if (nextCurrent !== null) setCurrentPage(nextCurrent);
    }, { root, threshold: [0, 0.25, 0.5, 0.75, 1] });
    for (const slot of pageSlotsRef.current.values()) observer.observe(slot);
    return () => observer.disconnect();
  }, [pageLayouts.length]);

  useEffect(() => {
    const pageNumber = citationLocation?.pageNo ?? targetPageNo;
    if (!loaded || pageNumber == null || pageNumber < 1 || pageNumber > loaded.pages.length) {
      setExactPositionUnavailable(false);
      setForcedPage(null);
      return;
    }
    setForcedPage(pageNumber);
    const exact = citationLocation?.pageNo === pageNumber && citationLocation.lineRects.length > 0;
    setExactPositionUnavailable(!exact);
    const key = `${paperId}:${pageNumber}:${exact ? "exact" : "page"}`;
    jumpKeyRef.current = key;
    if (!exact) {
      requestAnimationFrame(() => {
        if (jumpKeyRef.current === key) pageSlotsRef.current.get(pageNumber)?.scrollIntoView({ block: "center" });
      });
    }
  }, [citationLocation, loaded, paperId, targetPageNo]);

  const handleFirstHighlight = useCallback((element: HTMLDivElement | null) => {
    if (!element || !citationLocation) return;
    const key = `${paperId}:${citationLocation.pageNo}:exact`;
    if (jumpKeyRef.current !== key) return;
    jumpKeyRef.current = null;
    element.scrollIntoView({ block: "center" });
  }, [citationLocation, paperId]);

  const changeScale = useCallback((nextScale: number) => {
    fitWidthRef.current = false;
    setScale(nextScale);
  }, []);

  const fitWidth = useCallback(() => {
    fitWidthRef.current = true;
    scheduleFitWidth();
  }, [scheduleFitWidth]);

  if (loading) {
    return <section className="pdf-document-state" aria-label={`${filename} PDF 阅读器`}><p>正在加载 PDF 文档…</p></section>;
  }
  if (loadError || !loaded) {
    return (
      <section className="pdf-document-state" aria-label={`${filename} PDF 阅读器`} role="alert">
        <p>PDF 文档无法加载。文件可能已加密、损坏，或当前无权访问。</p>
        <button type="button" className="button button-small" onClick={retry}>重试加载文档</button>
      </section>
    );
  }

  return (
    <section className="pdf-document-viewer" aria-label={`${filename} PDF 阅读器`}>
      <PdfToolbar
        currentPage={currentPage}
        pageCount={pageLayouts.length}
        scale={scale}
        onScaleChange={changeScale}
        onFitWidth={fitWidth}
        onRotate={(delta) => setUserRotation((rotation) => normalizeRotation(rotation + delta))}
      />
      {exactPositionUnavailable ? <p className="pdf-location-notice" role="status">该引用暂无精确位置</p> : null}
      <div ref={scrollRef} className="pdf-scroll-container">
        {pageLayouts.map((page) => {
          const slotStyle: CSSProperties = { width: page.width * scale, height: page.height * scale };
          return (
            <div
              key={page.pageNumber}
              ref={(element) => {
                if (element) pageSlotsRef.current.set(page.pageNumber, element);
                else pageSlotsRef.current.delete(page.pageNumber);
              }}
              className="pdf-page-slot"
              data-page-number={page.pageNumber}
              data-testid={`pdf-page-slot-${page.pageNumber}`}
              style={slotStyle}
            >
              <PdfPageView
                document={loaded.document}
                pageNumber={page.pageNumber}
                active={activePages.has(page.pageNumber)}
                scale={scale}
                rotation={page.rotation}
                location={citationLocation}
                onFirstHighlight={handleFirstHighlight}
              />
            </div>
          );
        })}
      </div>
    </section>
  );
}
