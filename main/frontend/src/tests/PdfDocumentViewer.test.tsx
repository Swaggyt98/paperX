// @vitest-environment jsdom

import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { useLayoutEffect } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { PdfDocumentViewer } from "@/components/paper/PdfDocumentViewer";
import type { PdfLocation } from "@/types";

const pdfMocks = vi.hoisted(() => ({ getDocument: vi.fn(), loadPdfJs: vi.fn() }));
const pageViewMocks = vi.hoisted(() => ({ autoHighlight: true }));

vi.mock("@/lib/pdfjs", () => ({ loadPdfJs: pdfMocks.loadPdfJs }));
vi.mock("@/components/paper/pdf/PdfPageView", () => ({
  PdfPageView: ({ active, location, onFirstHighlight, pageNumber, rotation, scale }: {
    active: boolean;
    location: PdfLocation | null;
    onFirstHighlight?: (element: HTMLDivElement | null) => void;
    pageNumber: number;
    rotation: number;
    scale: number;
  }) => (
    <div
      ref={(element) => {
        if (element && active && location?.pageNo === pageNumber && pageViewMocks.autoHighlight) onFirstHighlight?.(element);
      }}
      data-active={active}
      data-rotation={rotation}
      data-scale={scale}
      data-testid={`pdf-page-${pageNumber}`}
    />
  ),
}));

type ObserverEntry = Pick<IntersectionObserverEntry, "intersectionRatio" | "isIntersecting" | "target">;

const intersectionObservers: Array<{ callback: IntersectionObserverCallback; observe: ReturnType<typeof vi.fn>; disconnect: ReturnType<typeof vi.fn> }> = [];
const resizeObservers: Array<{ callback: ResizeObserverCallback; observe: ReturnType<typeof vi.fn>; disconnect: ReturnType<typeof vi.fn> }> = [];

class IntersectionObserverMock {
  readonly observe = vi.fn();
  readonly disconnect = vi.fn();
  readonly unobserve = vi.fn();
  readonly root = null;
  readonly rootMargin = "0px";
  readonly thresholds = [0];
  constructor(readonly callback: IntersectionObserverCallback) { intersectionObservers.push(this); }
  takeRecords() { return []; }
}

class ResizeObserverMock {
  readonly observe = vi.fn();
  readonly disconnect = vi.fn();
  readonly unobserve = vi.fn();
  constructor(readonly callback: ResizeObserverCallback) { resizeObservers.push(this); }
}

// @ts-expect-error - jsdom mock
globalThis.IntersectionObserver = IntersectionObserverMock as unknown as typeof IntersectionObserver;
// @ts-expect-error - jsdom mock
globalThis.ResizeObserver = ResizeObserverMock as unknown as typeof ResizeObserver;

function createDocument(intrinsicRotations = [0, 0, 0]) {
  const pages = intrinsicRotations.map((rotate, index) => ({
    rotate,
    getViewport: vi.fn(({ scale, rotation = rotate }: { scale: number; rotation?: number }) => {
      const portrait = rotation % 180 === 0;
      const width = (580 + index * 20) * scale;
      const height = (820 + index * 20) * scale;
      return { width: portrait ? width : height, height: portrait ? height : width };
    }),
  }));
  const document = {
    numPages: pages.length,
    getPage: vi.fn((pageNumber: number) => Promise.resolve(pages[pageNumber - 1])),
    destroy: vi.fn(() => Promise.resolve()),
  };
  const loadingTask = { promise: Promise.resolve(document), destroy: vi.fn(() => Promise.resolve()) };
  pdfMocks.getDocument.mockReturnValue(loadingTask);
  pdfMocks.loadPdfJs.mockResolvedValue({ getDocument: pdfMocks.getDocument });
  return { document, loadingTask, pages };
}

function triggerIntersection(entries: ObserverEntry[]) {
  const observer = intersectionObservers.at(-1);
  if (!observer) throw new Error("IntersectionObserver was not created");
  observer.callback(entries as IntersectionObserverEntry[], observer as never);
}

function triggerResize(width: number) {
  const observer = resizeObservers.at(-1);
  if (!observer) throw new Error("ResizeObserver was not created");
  observer.callback([{ contentRect: { width } } as ResizeObserverEntry], observer as never);
}

function controllableAnimationFrames() {
  let nextId = 1;
  const callbacks = new Map<number, FrameRequestCallback>();
  const cancel = vi.fn((id: number) => callbacks.delete(id));
  vi.stubGlobal("requestAnimationFrame", vi.fn((callback: FrameRequestCallback) => {
    const id = nextId++;
    callbacks.set(id, callback);
    return id;
  }));
  vi.stubGlobal("cancelAnimationFrame", cancel);
  return {
    callbacks,
    cancel,
    flush() {
      const pending = [...callbacks.entries()];
      callbacks.clear();
      act(() => pending.forEach(([, callback]) => callback(0)));
    },
  };
}

function rect(top: number, bottom: number, left = 0, right = 600): DOMRect {
  return {
    x: left,
    y: top,
    top,
    bottom,
    left,
    right,
    width: right - left,
    height: bottom - top,
    toJSON: () => ({}),
  };
}

function BeforePassiveEffects({ callback }: { callback: FrameRequestCallback | null }) {
  useLayoutEffect(() => {
    callback?.(0);
  }, [callback]);
  return null;
}

const location: PdfLocation = {
  pageNo: 3,
  pageBox: [0, 0, 600, 840],
  pageWidth: 600,
  pageHeight: 840,
  sourceRotation: 0,
  lineRects: [[72, 700, 320, 716]],
};

beforeEach(() => {
  intersectionObservers.length = 0;
  resizeObservers.length = 0;
  pdfMocks.getDocument.mockReset();
  pdfMocks.loadPdfJs.mockReset();
  pageViewMocks.autoHighlight = true;
  vi.stubGlobal("IntersectionObserver", IntersectionObserverMock);
  vi.stubGlobal("ResizeObserver", ResizeObserverMock);
  vi.stubGlobal("requestAnimationFrame", (callback: FrameRequestCallback) => { callback(0); return 1; });
  vi.stubGlobal("cancelAnimationFrame", vi.fn());
  Object.defineProperty(HTMLElement.prototype, "scrollIntoView", { configurable: true, value: vi.fn() });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("PdfDocumentViewer", () => {
  it("keeps every placeholder mounted while activating only visible pages and their neighbours", async () => {
    createDocument();
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);

    await screen.findByTestId("pdf-page-slot-3");
    expect(screen.getAllByTestId(/pdf-page-slot-/)).toHaveLength(3);
    expect(screen.getByTestId("pdf-page-1")).toHaveAttribute("data-active", "true");
    expect(screen.getByTestId("pdf-page-2")).toHaveAttribute("data-active", "true");
    expect(screen.getByTestId("pdf-page-3")).toHaveAttribute("data-active", "false");
    const initialHeight = screen.getByTestId("pdf-page-slot-1").style.height;

    await waitFor(() => expect(intersectionObservers).toHaveLength(1));
    triggerIntersection([{ target: screen.getByTestId("pdf-page-slot-2"), isIntersecting: true, intersectionRatio: 0.8 }]);
    await waitFor(() => expect(screen.getByTestId("pdf-page-3")).toHaveAttribute("data-active", "true"));

    triggerIntersection([
      { target: screen.getByTestId("pdf-page-slot-1"), isIntersecting: false, intersectionRatio: 0 },
      { target: screen.getByTestId("pdf-page-slot-2"), isIntersecting: false, intersectionRatio: 0 },
    ]);
    await waitFor(() => expect(screen.getByTestId("pdf-page-1")).toHaveAttribute("data-active", "false"));
    expect(screen.getByTestId("pdf-page-slot-1").style.height).toBe(initialHeight);
  });

  it("reports the page with the largest intersection ratio as current", async () => {
    createDocument();
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);
    await screen.findByText("第 1 页 / 3 页");

    triggerIntersection([
      { target: screen.getByTestId("pdf-page-slot-1"), isIntersecting: true, intersectionRatio: 0.3 },
      { target: screen.getByTestId("pdf-page-slot-2"), isIntersecting: true, intersectionRatio: 0.75 },
    ]);
    expect(await screen.findByText("第 2 页 / 3 页")).toBeInTheDocument();
  });

  it("uses fixed zoom steps, combines intrinsic rotation once, and refits on resize", async () => {
    createDocument([0, 90, 0]);
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);
    await screen.findByTestId("pdf-page-2");

    fireEvent.click(screen.getByRole("button", { name: "放大" }));
    expect(screen.getByTestId("pdf-page-2")).toHaveAttribute("data-scale", "1.25");
    fireEvent.click(screen.getByRole("button", { name: "顺时针旋转" }));
    expect(screen.getByTestId("pdf-page-2")).toHaveAttribute("data-rotation", "180");

    triggerResize(548);
    fireEvent.click(screen.getByRole("button", { name: "适合宽度" }));
    await waitFor(() => expect(screen.getByTestId("pdf-page-1")).toHaveAttribute("data-scale", "0.6682926829268293"));
    triggerResize(338);
    await waitFor(() => expect(screen.getByTestId("pdf-page-1")).toHaveAttribute("data-scale", "0.5"));
  });

  it("updates the current page from scroll geometry when IO thresholds do not fire", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);
    await screen.findByText("第 1 页 / 3 页");
    const scrollContainer = document.querySelector(".pdf-scroll-container") as HTMLDivElement;
    vi.spyOn(scrollContainer, "getBoundingClientRect").mockReturnValue(rect(0, 600));
    vi.spyOn(screen.getByTestId("pdf-page-slot-1"), "getBoundingClientRect").mockReturnValue(rect(-300, 100));
    vi.spyOn(screen.getByTestId("pdf-page-slot-2"), "getBoundingClientRect").mockReturnValue(rect(100, 600));
    vi.spyOn(screen.getByTestId("pdf-page-slot-3"), "getBoundingClientRect").mockReturnValue(rect(620, 1480));

    fireEvent.scroll(scrollContainer);
    frames.flush();

    expect(screen.getByText("第 2 页 / 3 页")).toBeInTheDocument();
  });

  it("uses clipped two-dimensional area to rank mixed-width rotated pages", async () => {
    const frames = controllableAnimationFrames();
    createDocument([0, 90, 0]);
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);
    await screen.findByText("第 1 页 / 3 页");
    const scrollContainer = document.querySelector(".pdf-scroll-container") as HTMLDivElement;
    vi.spyOn(scrollContainer, "getBoundingClientRect").mockReturnValue(rect(0, 600, 0, 500));
    vi.spyOn(screen.getByTestId("pdf-page-slot-1"), "getBoundingClientRect").mockReturnValue(rect(0, 400, 450, 1050));
    vi.spyOn(screen.getByTestId("pdf-page-slot-2"), "getBoundingClientRect").mockReturnValue(rect(300, 800, 0, 400));
    vi.spyOn(screen.getByTestId("pdf-page-slot-3"), "getBoundingClientRect").mockReturnValue(rect(620, 1480, 0, 620));

    fireEvent.scroll(scrollContainer);
    frames.flush();

    expect(screen.getByText("第 2 页 / 3 页")).toBeInTheDocument();
  });

  it("cancels pending fit-width work when manual zoom leaves fit mode", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);
    await screen.findByTestId("pdf-page-1");
    triggerResize(580);

    fireEvent.click(screen.getByRole("button", { name: "适合宽度" }));
    expect(frames.callbacks.size).toBe(1);
    fireEvent.click(screen.getByRole("button", { name: "放大" }));
    frames.flush();

    expect(screen.getByTestId("pdf-page-1")).toHaveAttribute("data-scale", "1.25");
    expect(frames.cancel).toHaveBeenCalled();
  });

  it("cancels pending fit-width work when a different paper resets the viewer", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    const { rerender } = render(<PdfDocumentViewer paperId={4001} filename="first.pdf" />);
    await screen.findByTestId("pdf-page-1");
    triggerResize(580);
    fireEvent.click(screen.getByRole("button", { name: "适合宽度" }));
    expect(frames.callbacks.size).toBe(1);

    rerender(<PdfDocumentViewer paperId={4002} filename="second.pdf" />);
    frames.flush();

    expect(await screen.findByTestId("pdf-page-1")).toHaveAttribute("data-scale", "1");
    expect(frames.cancel).toHaveBeenCalled();
  });

  it("invalidates a pending fit callback during render before target effects flush", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    const { rerender } = render(
      <>
        <PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={null} />
        <BeforePassiveEffects callback={null} />
      </>,
    );
    await screen.findByTestId("pdf-page-1");
    triggerResize(435);
    fireEvent.click(screen.getByRole("button", { name: "适合宽度" }));
    const staleFitCallback = [...frames.callbacks.values()][0] ?? null;
    expect(staleFitCallback).not.toBeNull();

    rerender(
      <>
        <PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={2} />
        <BeforePassiveEffects callback={staleFitCallback} />
      </>,
    );

    expect(screen.getByTestId("pdf-page-1")).toHaveAttribute("data-scale", "1");
  });

  it("activates a citation target before scrolling its first highlight", async () => {
    createDocument();
    const scrollIntoView = vi.mocked(HTMLElement.prototype.scrollIntoView);
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={3} citationLocation={location} />);

    await waitFor(() => expect(scrollIntoView).toHaveBeenCalled());
    expect(screen.getByTestId("pdf-page-3")).toHaveAttribute("data-active", "true");
    expect(scrollIntoView).toHaveBeenCalledWith({ block: "center" });
    expect(screen.queryByText("该引用暂无精确位置")).toBeNull();
  });

  it("keeps an offscreen citation target active until its highlight is ready", async () => {
    pageViewMocks.autoHighlight = false;
    createDocument();
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={3} citationLocation={location} />);
    await waitFor(() => expect(intersectionObservers).toHaveLength(1));
    await waitFor(() => expect(screen.getByTestId("pdf-page-3")).toHaveAttribute("data-active", "true"));

    act(() => {
      triggerIntersection([
        { target: screen.getByTestId("pdf-page-slot-1"), isIntersecting: true, intersectionRatio: 0.9 },
        { target: screen.getByTestId("pdf-page-slot-3"), isIntersecting: false, intersectionRatio: 0 },
      ]);
    });

    await waitFor(() => expect(screen.getByTestId("pdf-page-3")).toHaveAttribute("data-active", "true"));
  });

  it("scrolls to the target page and explains when exact citation geometry is unavailable", async () => {
    createDocument();
    const scrollIntoView = vi.mocked(HTMLElement.prototype.scrollIntoView);
    render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={3} citationLocation={null} />);

    expect(await screen.findByText("该引用暂无精确位置")).toBeInTheDocument();
    await waitFor(() => expect(scrollIntoView).toHaveBeenCalledWith({ block: "center" }));
    expect(screen.getByTestId("pdf-page-3")).toHaveAttribute("data-active", "true");
  });

  it("cancels a pending page-only jump when its target is cleared", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    const scrollIntoView = vi.mocked(HTMLElement.prototype.scrollIntoView);
    const { rerender } = render(
      <PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={3} citationLocation={null} />,
    );
    await waitFor(() => expect(frames.callbacks.size).toBe(1));

    rerender(<PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={null} citationLocation={null} />);
    frames.flush();

    expect(scrollIntoView).not.toHaveBeenCalled();
    expect(frames.cancel).toHaveBeenCalled();
  });

  it("cancels an obsolete page-only jump when its target changes", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    const { rerender } = render(
      <PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={3} citationLocation={null} />,
    );
    await waitFor(() => expect(frames.callbacks.size).toBe(1));
    const oldTargetScroll = vi.fn();
    const nextTargetScroll = vi.fn();
    Object.defineProperty(screen.getByTestId("pdf-page-slot-3"), "scrollIntoView", { configurable: true, value: oldTargetScroll });
    Object.defineProperty(screen.getByTestId("pdf-page-slot-2"), "scrollIntoView", { configurable: true, value: nextTargetScroll });

    rerender(<PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={2} citationLocation={null} />);
    await waitFor(() => expect(frames.callbacks.size).toBe(1));
    frames.flush();

    expect(oldTargetScroll).not.toHaveBeenCalled();
    expect(nextTargetScroll).toHaveBeenCalledWith({ block: "center" });
  });

  it("cancels a pending page-only jump when the viewer unmounts", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    const scrollIntoView = vi.mocked(HTMLElement.prototype.scrollIntoView);
    const { unmount } = render(
      <PdfDocumentViewer paperId={4001} filename="attention.pdf" targetPageNo={3} citationLocation={null} />,
    );
    await waitFor(() => expect(frames.callbacks.size).toBe(1));

    unmount();
    frames.flush();

    expect(scrollIntoView).not.toHaveBeenCalled();
    expect(frames.cancel).toHaveBeenCalled();
  });

  it("invalidates a pending jump callback during render before paper effects flush", async () => {
    const frames = controllableAnimationFrames();
    createDocument();
    const { rerender } = render(
      <>
        <PdfDocumentViewer paperId={4001} filename="first.pdf" targetPageNo={3} />
        <BeforePassiveEffects callback={null} />
      </>,
    );
    await waitFor(() => expect(frames.callbacks.size).toBe(1));
    const staleJumpCallback = [...frames.callbacks.values()][0] ?? null;
    const oldTargetScroll = vi.fn();
    Object.defineProperty(screen.getByTestId("pdf-page-slot-3"), "scrollIntoView", { configurable: true, value: oldTargetScroll });

    rerender(
      <>
        <PdfDocumentViewer paperId={4002} filename="second.pdf" targetPageNo={3} />
        <BeforePassiveEffects callback={staleJumpCallback} />
      </>,
    );

    expect(oldTargetScroll).not.toHaveBeenCalled();
  });

  it("shows a document-level retry without a secondary renderer", async () => {
    pdfMocks.loadPdfJs.mockRejectedValueOnce(new Error("broken PDF"));
    createDocument();
    render(<PdfDocumentViewer paperId={4001} filename="broken.pdf" />);

    fireEvent.click(await screen.findByRole("button", { name: "重试加载文档" }));
    expect(await screen.findByTestId("pdf-page-slot-3")).toBeInTheDocument();
  });

  it("destroys the PDF.js loading task when the viewer unmounts", async () => {
    const { loadingTask } = createDocument();
    const { unmount } = render(<PdfDocumentViewer paperId={4001} filename="attention.pdf" />);
    await screen.findByTestId("pdf-page-slot-3");

    unmount();

    expect(loadingTask.destroy).toHaveBeenCalledTimes(1);
  });
});