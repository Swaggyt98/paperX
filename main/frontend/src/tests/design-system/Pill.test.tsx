// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { Pill } from "@/components/design-system";

afterEach(() => cleanup());

describe("Pill", () => {
  it("renders label text", () => {
    render(<Pill tone="success">已解析</Pill>);
    expect(screen.getByText("已解析")).toBeTruthy();
  });

  it("applies tone color classes", () => {
    const { container } = render(<Pill tone="danger">失败</Pill>);
    expect((container.firstChild as HTMLElement).className).toMatch(/text-danger/);
  });

  it("renders an optional icon", () => {
    render(<Pill icon={<span data-testid="i">★</span>}>x</Pill>);
    expect(screen.getByTestId("i")).toBeTruthy();
  });
});
