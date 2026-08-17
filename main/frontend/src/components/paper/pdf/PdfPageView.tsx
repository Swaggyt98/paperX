"use client";

import { useEffect, useReducer, useRef, useState } from "react";
import type { CSSProperties } from "react";
import { TextLayer } from "pdfjs-dist";
import type { PageViewport, PDFDocumentProxy, PDFPageProxy, RenderTask } from "pdfjs-dist";
import { CitationHighlightLayer } from "@/components/paper/pdf/CitationHighlightLayer";
import type { PdfLocation } from "@/types";

export type PdfPageViewProps = {
  document: PDFDocumentProxy;
  pageNumber: number;
  active: boolean;
  scale: number;
  rotation: number;
  location: PdfLocation | null;
  onFirstHighlight?: (element: HTMLDivElement | null) => void;
};

type PageSize = { width: number; height: number };
type ViewportState = {
  document: PDFDocumentProxy;
  value: PageViewport;
  pageNumber: number;
  scale: number;
  rotation: number;
};
type PageError = {
  document: PDFDocumentProxy;
  message: string;
  pageNumber: number;
  scale: number;
  rotation: number;
};
type PageStyle = CSSProperties & {
  "--scale-round-x"?: string;
  "--scale-round-y"?: string;
  "--total-scale-factor"?: string;
};

const documentIds = new WeakMap<object, number>();
let nextDocumentId = 1;

function getDocumentId(document: PDFDocumentProxy) {
  let id = documentIds.get(document);
  if (!id) {
    id = nextDocumentId++;
    documentIds.set(document, id);
  }
  return id;
}

function isRenderingCancellation(error: unknown) {
  return typeof error === "object" && error !== null
    && (error as { name?: unknown }).name === "RenderingCancelledException";
}

export function PdfPageView({
  document,
  pageNumber,
  active,
  scale,
  rotation,
  location,
  onFirstHighlight,
}: PdfPageViewProps) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const textLayerRef = useRef<HTMLDivElement>(null);
  const generationRef = useRef(0);
  const [size, setSize] = useState<PageSize | null>(null);
  const [viewportState, setViewportState] = useState<ViewportState | null>(null);
  const [error, setError] = useState<PageError | null>(null);
  const [retryGeneration, retry] = useReducer((value) => value + 1, 0);

  useEffect(() => {
    let disposed = false;
    const generation = ++generationRef.current;
    let page: PDFPageProxy | null = null;
    let renderTask: RenderTask | null = null;
    let textLayer: TextLayer | null = null;
    let textLayerElement: HTMLDivElement | null = null;

    const isCurrent = () => !disposed && generation === generationRef.current;
    const releaseLayers = () => {
      renderTask?.cancel();
      textLayer?.cancel();

      const canvas = canvasRef.current;
      if (canvas) {
        canvas.width = 0;
        canvas.height = 0;
        canvas.style.width = "";
        canvas.style.height = "";
      }
      textLayerElement?.replaceChildren();
    };

    const renderPage = async () => {
      try {
        page = await document.getPage(pageNumber);
        if (!isCurrent()) {
          page.cleanup();
          return;
        }

        const viewport = page.getViewport({ scale, rotation });
        setSize({ width: viewport.width, height: viewport.height });
        setViewportState({ document, value: viewport, pageNumber, scale, rotation });

        if (!active) {
          page.cleanup();
          return;
        }

        const canvas = canvasRef.current;
        textLayerElement = textLayerRef.current;
        const context = canvas?.getContext("2d");
        if (!canvas || !textLayerElement || !context) {
          throw new Error("PDF 页面画布不可用");
        }

        setError(null);
        textLayerElement.replaceChildren();

        const devicePixelRatio = window.devicePixelRatio || 1;
        canvas.style.width = `${viewport.width}px`;
        canvas.style.height = `${viewport.height}px`;
        canvas.width = Math.floor(viewport.width * devicePixelRatio);
        canvas.height = Math.floor(viewport.height * devicePixelRatio);

        textLayer = new TextLayer({
          textContentSource: page.streamTextContent(),
          container: textLayerElement,
          viewport,
        });
        renderTask = page.render({
          canvas: null,
          canvasContext: context,
          viewport,
          transform: devicePixelRatio === 1 ? undefined : [devicePixelRatio, 0, 0, devicePixelRatio, 0, 0],
        });

        await Promise.all([renderTask.promise, textLayer.render()]);
      } catch (renderError) {
        if (!isCurrent() || isRenderingCancellation(renderError)) return;

        releaseLayers();
        page?.cleanup();
        setError({ document, message: "此页无法渲染。", pageNumber, scale, rotation });
      }
    };

    void renderPage();

    return () => {
      disposed = true;
      releaseLayers();
      page?.cleanup();
    };
  }, [active, document, pageNumber, retryGeneration, rotation, scale]);

  const renderedViewport = viewportState?.document === document
    && viewportState.pageNumber === pageNumber
    && viewportState.scale === scale
    && viewportState.rotation === rotation
    ? viewportState.value
    : null;
  const pageStyle: PageStyle | undefined = size
    ? {
      width: `${size.width}px`,
      height: `${size.height}px`,
      ...(renderedViewport ? {
        "--scale-round-x": "1px",
        "--scale-round-y": "1px",
        "--total-scale-factor": `${renderedViewport.scale * renderedViewport.userUnit}`,
      } : {}),
    }
    : undefined;
  const currentError = error?.document === document
    && error.pageNumber === pageNumber
    && error.scale === scale
    && error.rotation === rotation
    ? error
    : null;
  const textLayerKey = `${getDocumentId(document)}:${pageNumber}:${scale}:${rotation}:${active}:${retryGeneration}`;

  return (
    <section
      className="pdf-page-view"
      data-active={active}
      data-rotation={rotation}
      data-scale={scale}
      data-testid={`pdf-page-${pageNumber}`}
      style={pageStyle}
      aria-label={`PDF 第 ${pageNumber} 页`}
    >
      <canvas
        ref={canvasRef}
        className="pdf-page-canvas"
        data-testid="pdf-page-canvas"
        width={0}
        height={0}
        style={{ visibility: renderedViewport ? "visible" : "hidden" }}
      />
      {active && renderedViewport ? (
        <CitationHighlightLayer
          pageNumber={pageNumber}
          location={location}
          viewport={renderedViewport}
          onFirstRect={onFirstHighlight}
        />
      ) : null}
      <div
        ref={textLayerRef}
        key={textLayerKey}
        className="textLayer pdf-text-layer"
        data-testid="pdf-text-layer"
        hidden={!renderedViewport}
      />
      {active && currentError ? (
        <div className="pdf-page-error" role="alert">
          <p>{currentError.message}</p>
          <button type="button" className="button button-small" onClick={() => { setError(null); retry(); }}>
            重试此页
          </button>
        </div>
      ) : null}
    </section>
  );
}
