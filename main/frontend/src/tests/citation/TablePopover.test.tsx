// @vitest-environment jsdom

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { TableCitationPopover } from "@/components/citation/TableCitationPopover";

afterEach(() => {
  cleanup();
});

describe("TableCitationPopover", () => {
  it("renders caption and rows", () => {
    render(
      <TableCitationPopover
        table={{
          tableNo: 1,
          caption: "Comparison",
          pageNo: 3,
          bbox: [0, 0, 1, 1],
          rows: [
            ["method", "acc"],
            ["M1", "0.9"],
          ],
        }}
      />,
    );
    expect(screen.getByText("Comparison")).toBeInTheDocument();
    expect(screen.getByText("M1")).toBeInTheDocument();
    expect(screen.getByText("0.9")).toBeInTheDocument();
  });

  it("renders caption only when rows are empty", () => {
    render(
      <TableCitationPopover
        table={{
          tableNo: 2,
          caption: "Empty Table",
          pageNo: 5,
          bbox: [0, 0, 1, 1],
          rows: [],
        }}
      />,
    );
    expect(screen.getByText("Empty Table")).toBeInTheDocument();
  });
});
