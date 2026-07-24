// @vitest-environment jsdom

import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { PdfPreviewPanel } from "@/components/paper/PdfPreviewPanel";
import { apiClient } from "@/lib/api";
import { setAccessToken, type StorageLike } from "@/lib/auth";

function createMemoryStorage(): StorageLike {
  const values = new Map<string, string>();
  return {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => values.set(key, value),
    removeItem: (key: string) => values.delete(key),
  };
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("paper PDF preview", () => {
  it("fetches a protected PDF file as a blob with the access token", async () => {
    const storage = createMemoryStorage();
    vi.stubGlobal("window", { localStorage: storage, dispatchEvent: vi.fn() });
    setAccessToken("access-token", storage);
    const fetch = vi.fn(async () => new Response(new Blob(["pdf"], { type: "application/pdf" }), { status: 200 }));
    vi.stubGlobal("fetch", fetch);

    await expect(apiClient.getPaperFileBlob(4001)).resolves.toBeInstanceOf(Blob);
    expect(fetch.mock.calls[0][0]).toBe("/api/v1/papers/4001/file");
    expect(fetch.mock.calls[0][1]?.headers.get("Authorization")).toBe("Bearer access-token");
  });

  it("renders a PDF iframe after creating an object URL", async () => {
    vi.spyOn(apiClient, "getPaperFileBlob").mockResolvedValueOnce(new Blob(["pdf"], { type: "application/pdf" }));
    vi.stubGlobal("URL", {
      createObjectURL: vi.fn(() => "blob:paper-4001"),
      revokeObjectURL: vi.fn(),
    });

    render(<PdfPreviewPanel paperId={4001} filename="attention.pdf" targetPageNo={3} />);

    expect(screen.getByText(/正在加载 PDF 预览/)).toBeTruthy();
    await waitFor(() => expect(screen.getByTitle("attention.pdf PDF 预览")).toBeTruthy());
    expect(screen.getByTitle("attention.pdf PDF 预览").getAttribute("src")).toBe("blob:paper-4001#page=3");
  });
});