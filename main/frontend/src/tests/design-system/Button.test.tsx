// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { Button } from "@/components/design-system";

afterEach(() => cleanup());

describe("Button", () => {
  it("renders text content", () => {
    render(<Button>保存</Button>);
    expect(screen.getByRole("button", { name: "保存" })).toBeTruthy();
  });

  it("defaults to type=button to avoid accidental form submit", () => {
    render(<Button>点击</Button>);
    expect(screen.getByRole("button")).toHaveAttribute("type", "button");
  });

  it("applies variant and size classes", () => {
    render(<Button variant="outline" size="lg">取消</Button>);
    const btn = screen.getByRole("button");
    expect(btn.className).toMatch(/border-border-strong/);
    expect(btn.className).toMatch(/h-11/);
  });

  it("renders iconLeft and iconRight", () => {
    render(
      <Button iconLeft={<span data-testid="l">L</span>} iconRight={<span data-testid="r">R</span>}>
        go
      </Button>
    );
    expect(screen.getByTestId("l")).toBeTruthy();
    expect(screen.getByTestId("r")).toBeTruthy();
  });

  it("fires onClick handler", () => {
    const fn = vi.fn();
    render(<Button onClick={fn}>点</Button>);
    fireEvent.click(screen.getByRole("button"));
    expect(fn).toHaveBeenCalledTimes(1);
  });

  it("disables when loading or disabled", () => {
    const { rerender } = render(<Button loading>busy</Button>);
    expect(screen.getByRole("button")).toBeDisabled();
    rerender(<Button disabled>no</Button>);
    expect(screen.getByRole("button")).toBeDisabled();
  });

  it("forwards refs to the underlying button", () => {
    const ref = { current: null as HTMLButtonElement | null };
    render(<Button ref={ref}>ref</Button>);
    expect(ref.current).toBeInstanceOf(HTMLButtonElement);
  });
});
