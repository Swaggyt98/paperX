// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { Card } from "@/components/design-system";

afterEach(() => cleanup());

describe("Card", () => {
  it("renders children inside a rounded panel", () => {
    const { container } = render(<Card>hello</Card>);
    expect(container.firstChild).toBeInstanceOf(HTMLDivElement);
    expect(screen.getByText("hello")).toBeTruthy();
  });

  it("supports padding variants", () => {
    const { rerender, container } = render(<Card padding="lg">x</Card>);
    expect((container.firstChild as HTMLElement).className).toMatch(/p-6/);
    rerender(<Card padding="none">x</Card>);
    expect((container.firstChild as HTMLElement).className).not.toMatch(/p-/);
  });

  it("toggles hoverable styles", () => {
    const { container } = render(<Card hoverable>h</Card>);
    expect((container.firstChild as HTMLElement).className).toMatch(/hover:border-brand/);
  });
});
