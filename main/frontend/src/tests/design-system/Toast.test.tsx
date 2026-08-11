// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { ToastProvider, useToast } from "@/components/design-system";

afterEach(() => cleanup());

function Harness() {
  const toast = useToast();
  return <button onClick={() => toast.show("已保存", "success")}>fire</button>;
}

describe("ToastProvider", () => {
  it("renders a toast via useToast().show", () => {
    render(
      <ToastProvider>
        <Harness />
      </ToastProvider>
    );
    act(() => {
      screen.getByText("fire").click();
    });
    expect(screen.getByText("已保存")).toBeTruthy();
  });
});
