// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { Dialog } from "@/components/design-system";

afterEach(() => cleanup());

describe("Dialog", () => {
  it("does not render when closed", () => {
    render(<Dialog open={false} onClose={() => {}}>body</Dialog>);
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("renders title and body when open", () => {
    render(<Dialog open onClose={() => {}} title={<span>title-x</span>}>body-y</Dialog>);
    expect(screen.getByRole("dialog")).toBeTruthy();
    expect(screen.getByText("title-x")).toBeTruthy();
    expect(screen.getByText("body-y")).toBeTruthy();
  });

  it("calls onClose when clicking the backdrop", () => {
    const onClose = vi.fn();
    render(<Dialog open onClose={onClose}>x</Dialog>);
    fireEvent.click(screen.getByRole("dialog"));
    expect(onClose).toHaveBeenCalled();
  });

  it("calls onClose on Escape key", () => {
    const onClose = vi.fn();
    render(<Dialog open onClose={onClose}>x</Dialog>);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).toHaveBeenCalled();
  });
});
