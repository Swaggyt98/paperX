// @vitest-environment jsdom

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { FormulaCitationTooltip } from "@/components/citation/FormulaCitationTooltip";

afterEach(() => {
  cleanup();
});

describe("FormulaCitationTooltip", () => {
  it("renders KaTeX for non-null latex", () => {
    const { container } = render(
      <FormulaCitationTooltip
        formula={{
          formulaNo: 1,
          pageNo: 1,
          bbox: [0, 0, 1, 1],
          latex: "x^2",
          displayMode: "display",
        }}
      />,
    );
    expect(container.querySelector(".katex")).toBeInTheDocument();
  });

  it("renders fallback when latex is null", () => {
    render(
      <FormulaCitationTooltip
        formula={{
          formulaNo: 2,
          pageNo: 1,
          bbox: [0, 0, 1, 1],
          latex: null,
          displayMode: "inline",
        }}
      />,
    );
    expect(screen.getByText(/LaTeX 提取失败/)).toBeInTheDocument();
  });
});
