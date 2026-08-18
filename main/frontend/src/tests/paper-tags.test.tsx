// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { apiClient, ApiClientError } from "@/lib/api";
import { PaperTagFilter } from "@/components/paper/PaperTagFilter";
import { PaperTagsEditor } from "@/components/paper/PaperTagsEditor";
import type { Paper } from "@/types";

const basePaper: Paper = {
  id: 4001,
  knowledgeBaseId: 3001,
  originalFilename: "alpha.pdf",
  status: "PARSED",
  fileSize: 100,
  pageCount: 4,
  createdAt: "2026-07-18T06:00:00Z",
  tags: ["alpha", "llm"],
};

beforeEach(() => {
  vi.spyOn(apiClient, "listPaperTagCandidates").mockResolvedValue({ tags: ["alpha", "llm", "rag"] });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("PaperTagFilter", () => {
  it("renders candidate chips and toggles selection", async () => {
    const onChange = vi.fn();
    render(<PaperTagFilter knowledgeBaseId={3001} selected={["alpha"]} onChange={onChange} />);
    const alphaButton = (await screen.findByRole("button", { name: "alpha" })) as HTMLButtonElement;
    expect(alphaButton.getAttribute("aria-pressed")).toBe("true");
    await waitFor(() => expect(screen.getByRole("button", { name: "rag" })).toBeTruthy());
    screen.getByRole("button", { name: "rag" }).click();
    expect(onChange).toHaveBeenCalledWith(["alpha", "rag"]);
  });

  it("clears the filter via the explicit clear button", async () => {
    const onChange = vi.fn();
    render(<PaperTagFilter knowledgeBaseId={3001} selected={["alpha", "rag"]} onChange={onChange} />);
    const clear = await screen.findByRole("button", { name: "清除筛选" });
    clear.click();
    expect(onChange).toHaveBeenCalledWith([]);
  });

  it("renders nothing when no candidates exist", async () => {
    vi.mocked(apiClient.listPaperTagCandidates).mockResolvedValueOnce({ tags: [] });
    const { container } = render(<PaperTagFilter knowledgeBaseId={3001} selected={[]} onChange={() => undefined} />);
    await waitFor(() => expect(container.firstChild).toBeNull());
  });
});

describe("PaperTagsEditor", () => {
  it("shows existing tags and supports removal", async () => {
    const update = vi.spyOn(apiClient, "updatePaperTags").mockResolvedValue({
      paper: { ...basePaper, tags: ["llm"] },
      candidates: ["alpha", "llm", "rag"],
    });
    const onUpdated = vi.fn();
    render(<PaperTagsEditor knowledgeBaseId={3001} paper={basePaper} onUpdated={onUpdated} />);
    const current = (await screen.findByTestId("paper-tags-current")) as HTMLElement;
    expect(current.textContent).toContain("alpha");
    screen.getByRole("button", { name: "移除 alpha" }).click();
    await waitFor(() => expect(update).toHaveBeenCalledWith(4001, ["llm"]));
    expect(onUpdated).toHaveBeenCalled();
  });

  it("surfaces backend error codes from update failures", async () => {
    vi.spyOn(apiClient, "updatePaperTags").mockRejectedValueOnce(new ApiClientError(400, "PAPER_TAGS_INVALID", "Duplicate tag: alpha"));
    render(<PaperTagsEditor knowledgeBaseId={3001} paper={basePaper} onUpdated={() => undefined} />);
    const input = (await screen.findByLabelText("添加新标签")) as HTMLInputElement;
    input.value = "alpha";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    expect((screen.getByRole("button", { name: "添加" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("applies a suggested candidate from the list", async () => {
    const update = vi.spyOn(apiClient, "updatePaperTags").mockResolvedValue({
      paper: { ...basePaper, tags: ["alpha", "llm", "rag"] },
      candidates: ["alpha", "llm", "rag"],
    });
    render(<PaperTagsEditor knowledgeBaseId={3001} paper={basePaper} onUpdated={() => undefined} />);
    const suggestion = await screen.findByRole("button", { name: "rag" });
    suggestion.click();
    await waitFor(() => expect(update).toHaveBeenCalledWith(4001, ["alpha", "llm", "rag"]));
  });
});