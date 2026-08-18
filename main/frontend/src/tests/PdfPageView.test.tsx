// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { PdfPageView } from "@/components/paper/pdf/PdfPageView";
import type { PdfLocation } from "@/types";

const textLayerMocks = vi.hoisted(() => ({
  render: vi.fn(),
  cancel: vi.fn(),
  containers: [] as HTMLElement[],
}));

vi.mock("pdfjs-dist", () => ({
  TextLayer: class {
    private readonly container: HTMLElement;

    constructor({ container }: { container: HTMLElement }) {
      this.container = container;
      textLayerMocks.containers.push(container);
    }

    render() {
      return textLayerMocks.render(this.container);
    }

    cancel() {
      textLayerMocks.cancel();
    }
  },
  PageViewport: class {},
  PDFDocumentProxy: class {},
  PDFPageProxy: class {},
  RenderTask: class {},
}));

const location: PdfLocation = {
  pageNo: 3,
  pageBox: [0, 0, 600, 800],
  pageWidth: 600,
  pageHeight: 800,
  sourceRotation: 0,
  lineRects: [[72, 700, 300, 714], [72, 682, 250, 696]],
};

function createPage({
  renderPromise = new Promise<void>(() => undefined),
  viewportScale = 1.25,
  userUnit = 1,
}: {
  renderPromise?: Promise<void>;
  viewportScale?: number;
  userUnit?: number;
} = {}) {
  const renderTask = {
    cancel: vi.fn(),
    promise: renderPromise,
  };
  const viewport = {
    width: 600,
    height: 800,
    scale: viewportScale,
    userUnit,
    convertToViewportPoint: (x: number, y: number) => [x, 800 - y] as [number, number],
  };
  const page = {
    getViewport: vi.fn(() => viewport),
    render: vi.fn(() => renderTask),
    streamTextContent: vi.fn(() => new ReadableStream()),
    cleanup: vi.fn(),
  };

  return { page, renderTask };
}

beforeEach(() => {
  textLayerMocks.render.mockReset();
  textLayerMocks.cancel.mockReset();
  textLayerMocks.containers.length = 0;
  textLayerMocks.render.mockImplementation((container: HTMLElement) => {
    container.append(document.createElement("span"));
    return Promise.resolve();
  });
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({} as CanvasRenderingContext2D);
  Object.defineProperty(window, "devicePixelRatio", { configurable: true, value: 2 });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("PdfPageView", () => {
  it("renders the canvas, selectable text, and every current-page citation line", async () => {
    const { page } = createPage();
    const document = { getPage: vi.fn().mockResolvedValue(page) };

    render(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(page.render).toHaveBeenCalledTimes(1));

    expect(textLayerMocks.render).toHaveBeenCalledTimes(1);
    expect(screen.getAllByTestId("pdf-citation-highlight")).toHaveLength(2);
    expect(screen.getByTestId("pdf-page-3")).toHaveStyle({ width: "600px", height: "800px" });
    expect(screen.getByTestId("pdf-page-3").style.getPropertyValue("--total-scale-factor")).toBe("1.25");
    expect(screen.getByTestId("pdf-page-3").style.getPropertyValue("--scale-round-x")).toBe("1px");
    expect(screen.getByTestId("pdf-page-3").style.getPropertyValue("--scale-round-y")).toBe("1px");
    expect(screen.getByTestId("pdf-page-canvas")).toHaveAttribute("width", "1200");
    expect(screen.getByTestId("pdf-page-canvas")).toHaveAttribute("height", "1600");
    expect(screen.getByTestId("pdf-text-layer")).toHaveClass("textLayer", "pdf-text-layer");
    expect(screen.getByTestId("pdf-text-layer")).not.toHaveAttribute("hidden");
    expect(screen.getByTestId("pdf-text-layer").childElementCount).toBe(1);
  });

  it("releases inactive page resources without changing its placeholder dimensions", async () => {
    const { page, renderTask } = createPage();
    const document = { getPage: vi.fn().mockResolvedValue(page) };
    const { rerender } = render(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(page.render).toHaveBeenCalledTimes(1));
    rerender(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active={false}
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(renderTask.cancel).toHaveBeenCalledTimes(1));

    expect(textLayerMocks.cancel).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId("pdf-page-canvas")).toHaveAttribute("width", "0");
    expect(screen.getByTestId("pdf-page-canvas")).toHaveAttribute("height", "0");
    expect(screen.getByTestId("pdf-text-layer").childElementCount).toBe(0);
    expect(screen.getByTestId("pdf-page-3")).toHaveStyle({ width: "600px", height: "800px" });
    expect(page.cleanup).toHaveBeenCalled();
  });

  it("does not allocate default canvas pixels for a page that starts inactive", async () => {
    const { page } = createPage();
    const document = { getPage: vi.fn().mockResolvedValue(page) };

    render(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active={false}
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(page.cleanup).toHaveBeenCalled());
    expect(screen.getByTestId("pdf-page-canvas")).toHaveAttribute("width", "0");
    expect(screen.getByTestId("pdf-page-canvas")).toHaveAttribute("height", "0");
    expect(page.render).not.toHaveBeenCalled();
  });

  it("shows a page-only retry for a render failure", async () => {
    const { page } = createPage({ renderPromise: Promise.reject(new Error("broken page")) });
    const document = { getPage: vi.fn().mockResolvedValue(page) };

    render(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    const retry = await screen.findByRole("button", { name: "重试此页" });
    expect(screen.getByRole("alert")).toHaveTextContent("此页无法渲染。");

    fireEvent.click(retry);
    await waitFor(() => expect(page.render).toHaveBeenCalledTimes(2));
  });

  it("does not turn a cancelled render into a page error", async () => {
    const cancelled = Object.assign(new Error("cancelled"), { name: "RenderingCancelledException" });
    const { page } = createPage({ renderPromise: Promise.reject(cancelled) });
    const document = { getPage: vi.fn().mockResolvedValue(page) };

    render(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(page.render).toHaveBeenCalledTimes(1));
    await Promise.resolve();
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("hides stale layers while a replacement document page is still loading", async () => {
    const first = createPage();
    const second = createPage();
    let resolveSecondPage: (page: typeof second.page) => void;
    const delayedSecondPage = new Promise<typeof second.page>((resolve) => {
      resolveSecondPage = resolve;
    });
    const firstDocument = { getPage: vi.fn().mockResolvedValue(first.page) };
    const secondDocument = { getPage: vi.fn().mockReturnValue(delayedSecondPage) };
    const { rerender } = render(
      <PdfPageView
        document={firstDocument as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(first.page.render).toHaveBeenCalledTimes(1));
    rerender(
      <PdfPageView
        document={secondDocument as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    expect(screen.queryByTestId("pdf-citation-highlight")).toBeNull();
    expect(screen.getByTestId("pdf-page-canvas")).toHaveStyle({ visibility: "hidden" });
    expect(screen.getByTestId("pdf-text-layer")).toHaveAttribute("hidden");

    resolveSecondPage!(second.page);
    await waitFor(() => expect(second.page.render).toHaveBeenCalledTimes(1));

    expect(screen.getAllByTestId("pdf-citation-highlight")).toHaveLength(2);
    expect(screen.getByTestId("pdf-page-canvas")).toHaveStyle({ visibility: "visible" });
    expect(screen.getByTestId("pdf-text-layer")).not.toHaveAttribute("hidden");
  });

  it("uses the runtime viewport user unit exactly once for the standard text-layer scale", async () => {
    const { page } = createPage({ viewportScale: 1.25, userUnit: 2 });
    const document = { getPage: vi.fn().mockResolvedValue(page) };

    render(
      <PdfPageView
        document={document as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(page.render).toHaveBeenCalledTimes(1));

    expect(screen.getByTestId("pdf-page-3").style.getPropertyValue("--total-scale-factor")).toBe("2.5");
  });

  it("keeps a cancelled text layer's late DOM write out of the replacement layer", async () => {
    const first = createPage();
    const second = createPage();
    let appendStaleText = () => undefined;
    textLayerMocks.render.mockImplementationOnce((container: HTMLElement) => {
      appendStaleText = () => {
        const stale = document.createElement("span");
        stale.textContent = "stale text";
        container.append(stale);
      };
      return new Promise<void>(() => undefined);
    });
    const firstDocument = { getPage: vi.fn().mockResolvedValue(first.page) };
    const secondDocument = { getPage: vi.fn().mockResolvedValue(second.page) };
    const { rerender } = render(
      <PdfPageView
        document={firstDocument as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );

    await waitFor(() => expect(first.page.render).toHaveBeenCalledTimes(1));
    rerender(
      <PdfPageView
        document={secondDocument as never}
        pageNumber={3}
        active
        scale={1}
        rotation={0}
        location={location}
      />,
    );
    await waitFor(() => expect(second.page.render).toHaveBeenCalledTimes(1));

    appendStaleText();

    expect(textLayerMocks.containers).toHaveLength(2);
    expect(textLayerMocks.containers[0]).not.toBe(textLayerMocks.containers[1]);
    expect(screen.getByTestId("pdf-text-layer")).not.toHaveTextContent("stale text");
  });
});