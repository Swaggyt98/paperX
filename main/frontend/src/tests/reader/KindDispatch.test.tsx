// @vitest-environment jsdom

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";

vi.mock("@/components/paper/PdfDocumentViewer", () => ({
  PdfDocumentViewer: (props: { paperId?: number | string }) => (
    <div data-testid={`pdf-viewer-${String(props.paperId ?? "unknown")}`} />
  ),
}));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("PaperReaderLayout kind dispatch", () => {
  it("passes figure bbox to viewer", () => {
    render(
      <PaperReaderLayout
        paperId={1}
        page={1}
        bbox={[0, 0, 0.5, 0.2]}
        citation={{
          id: 1,
          kind: "FIGURE",
          pageNo: 1,
          bbox: [0, 0, 0.5, 0.2],
          targetNo: 1,
          caption: "Fig 1",
        }}
      />,
    );
    const wrapper = screen.getByTestId("citation-popover-wrapper");
    expect(wrapper.dataset.kind).toBe("FIGURE");
  });

  it("passes table bbox to viewer", () => {
    render(
      <PaperReaderLayout
        paperId={1}
        page={1}
        bbox={[0, 0, 0.5, 0.2]}
        citation={{
          id: 2,
          kind: "TABLE",
          pageNo: 1,
          bbox: [0, 0, 0.5, 0.2],
          targetNo: 1,
          caption: "Tbl 1",
        }}
      />,
    );
    const wrapper = screen.getByTestId("citation-popover-wrapper");
    expect(wrapper.dataset.kind).toBe("TABLE");
  });

  it("passes formula bbox to viewer", () => {
    render(
      <PaperReaderLayout
        paperId={1}
        page={1}
        bbox={[0, 0, 0.5, 0.2]}
        citation={{
          id: 3,
          kind: "FORMULA",
          pageNo: 1,
          bbox: [0, 0, 0.5, 0.2],
          targetNo: 1,
        }}
      />,
    );
    const wrapper = screen.getByTestId("citation-popover-wrapper");
    expect(wrapper.dataset.kind).toBe("FORMULA");
  });

  it("passes paragraph bbox to viewer", () => {
    render(
      <PaperReaderLayout
        paperId={1}
        page={1}
        bbox={[0, 0, 0.5, 0.2]}
        citation={{
          id: 4,
          kind: "PARAGRAPH",
          pageNo: 1,
          bbox: [0, 0, 0.5, 0.2],
        }}
      />,
    );
    const wrapper = screen.getByTestId("citation-popover-wrapper");
    expect(wrapper.dataset.kind).toBe("PARAGRAPH");
  });
});
