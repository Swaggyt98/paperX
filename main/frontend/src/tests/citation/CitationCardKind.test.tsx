// @vitest-environment jsdom

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { CitationCard } from "@/components/citation/CitationCard";

const baseCitation = {
  id: 1,
  pageNo: 1,
  bbox: [0, 0, 10, 10] as [number, number, number, number],
};

afterEach(() => {
  cleanup();
});

describe("CitationCard kind icon", () => {
  it("renders paragraph icon for PARAGRAPH", () => {
    render(<CitationCard citation={{ ...baseCitation, kind: "PARAGRAPH" }} />);
    expect(screen.getByTestId("citation-kind-icon-PARAGRAPH")).toBeInTheDocument();
  });

  it("renders table icon for TABLE", () => {
    render(<CitationCard citation={{ ...baseCitation, kind: "TABLE", targetNo: 1, caption: "Tbl 1" }} />);
    expect(screen.getByTestId("citation-kind-icon-TABLE")).toBeInTheDocument();
    expect(screen.getByText("Tbl 1")).toBeInTheDocument();
  });

  it("renders figure icon for FIGURE", () => {
    render(<CitationCard citation={{ ...baseCitation, kind: "FIGURE", targetNo: 2, caption: "Fig 2" }} />);
    expect(screen.getByTestId("citation-kind-icon-FIGURE")).toBeInTheDocument();
  });

  it("renders formula icon for FORMULA", () => {
    render(<CitationCard citation={{ ...baseCitation, kind: "FORMULA", targetNo: 1 }} />);
    expect(screen.getByTestId("citation-kind-icon-FORMULA")).toBeInTheDocument();
  });
});
