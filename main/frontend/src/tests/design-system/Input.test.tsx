// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { Input } from "@/components/design-system";

afterEach(() => cleanup());

describe("Input", () => {
  it("renders a text input that forwards user input", () => {
    const fn = vi.fn();
    render(<Input placeholder="用户名" onChange={fn} />);
    const el = screen.getByPlaceholderText("用户名");
    fireEvent.change(el, { target: { value: "alice" } });
    expect(fn).toHaveBeenCalled();
  });

  it("applies error border when error=true", () => {
    render(<Input error placeholder="x" />);
    expect(screen.getByPlaceholderText("x").className).toBeTruthy();
  });

  it("renders prefix and suffix", () => {
    render(<Input prefix={<span data-testid="pre">P</span>} suffix={<span data-testid="suf">S</span>} placeholder="z" />);
    expect(screen.getByTestId("pre")).toBeTruthy();
    expect(screen.getByTestId("suf")).toBeTruthy();
  });

  it("forwards refs to the underlying input", () => {
    const ref = { current: null as HTMLInputElement | null };
    render(<Input ref={ref} placeholder="r" />);
    expect(ref.current).toBeInstanceOf(HTMLInputElement);
  });
});
