// @vitest-environment jsdom

import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { CitationCard } from "@/components/citation/CitationCard";
import { AnswerMessage } from "@/components/qa/AnswerMessage";
import { QaWorkspace } from "@/components/qa/QaWorkspace";
import { apiClient, ApiClientError } from "@/lib/api";

const citation = {
  citationId: 6301,
  label: "C1",
  paperId: 4001,
  paperTitle: "attention.pdf",
  paragraphId: 7001,
  pageNo: 3,
  quoteText: "Scaled dot-product attention divides by the square root of the key dimension.",
  supportClaim: "缩放可以稳定注意力分数。",
};

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("CitationCard", () => {
  it("FE-UNIT-001 renders, expands, and links a paragraph-level citation", () => {
    render(<CitationCard citation={citation} />);

    expect(screen.getByText("attention.pdf")).toBeTruthy();
    expect(screen.getByText("第 3 页")).toBeTruthy();
    expect(screen.queryByText(citation.quoteText)).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: /展开原文/ }));
    expect(screen.getByText(citation.quoteText)).toBeTruthy();
    expect(screen.getByRole("link", { name: "查看论文位置" }).getAttribute("href")).toBe(
      "/papers/4001?page=3&paragraphId=7001",
    );
  });

  it("loads bbox only on request and keeps ownership errors visible", async () => {
    vi.spyOn(apiClient, "getCitation").mockRejectedValueOnce({ code: "CITE_FORBIDDEN" });
    render(<CitationCard citation={citation} />);

    expect(apiClient.getCitation).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "加载完整定位" }));
    expect(await screen.findByText("CITE_FORBIDDEN")).toBeTruthy();
  });
});

describe("AnswerMessage", () => {
  it("renders safe GFM tables, evidence, uncertainty, and citations", () => {
    render(
      <AnswerMessage
        message={{
          messageId: 6202,
          role: "ASSISTANT",
          content: "## 依据\n\n| 方法 | 数据集 |\n| --- | --- |\n| Transformer | WMT |",
          answerMode: "table_compare",
          status: "ANSWERED",
          evidenceLevel: "MEDIUM",
          uncertainty: "当前知识库只包含一组实验结果。",
          missingEvidence: [],
          suggestedPaperDirections: [],
          createdAt: "2026-07-21T00:00:00Z",
          citations: [citation],
        }}
      />,
    );

    expect(screen.getByRole("table")).toBeTruthy();
    expect(screen.getByText("MEDIUM · 中等证据")).toBeTruthy();
    expect(screen.getByText("当前知识库只包含一组实验结果。")).toBeTruthy();
  });

  it("distinguishes refusal and failure and offers a non-sending retry", () => {
    const onRetry = vi.fn();
    const { rerender } = render(
      <AnswerMessage
        message={{
          messageId: 6203,
          role: "ASSISTANT",
          content: "当前个人知识库没有足够证据支持该问题。",
          answerMode: "concise",
          status: "REFUSED",
          evidenceLevel: null,
          errorCode: "QA_EVIDENCE_NOT_FOUND",
          uncertainty: "无法形成可靠结论。",
          missingEvidence: ["相关实验"],
          suggestedPaperDirections: ["补充任务论文"],
          createdAt: "2026-07-21T00:00:00Z",
          citations: [],
        }}
      />,
    );
    expect(screen.getByText("证据不足，未生成结论")).toBeTruthy();

    rerender(
      <AnswerMessage
        previousQuestion="保留的问题"
        onRetry={onRetry}
        message={{
          messageId: 6204,
          role: "ASSISTANT",
          content: "",
          answerMode: "concise",
          status: "FAILED",
          evidenceLevel: null,
          errorCode: "QA_MODEL_FAILED",
          uncertainty: null,
          missingEvidence: [],
          suggestedPaperDirections: [],
          createdAt: "2026-07-21T00:00:00Z",
          citations: [],
        }}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "重新编辑问题" }));
    expect(onRetry).toHaveBeenCalledWith("保留的问题");
  });
});

describe("QaWorkspace", () => {
  it("keeps the send error code after restoring a persisted failed message", async () => {
    vi.spyOn(apiClient, "listQaSessions").mockResolvedValueOnce({ list: [], total: 0 });
    vi.spyOn(apiClient, "createQaSession").mockResolvedValueOnce({ sessionId: 6101 });
    vi.spyOn(apiClient, "sendQaMessage").mockRejectedValueOnce(new ApiClientError(502, "QA_MODEL_FAILED", "failed"));
    vi.spyOn(apiClient, "getQaSession").mockResolvedValueOnce({
      session: { sessionId: 6101, knowledgeBaseId: 3001, title: "问题", createdAt: "", updatedAt: "" },
      messages: [
        { messageId: 6201, role: "USER", content: "问题", answerMode: null, evidenceLevel: null, status: "SUCCEEDED", errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "", citations: [] },
        { messageId: 6202, role: "ASSISTANT", content: "", answerMode: "concise", evidenceLevel: null, status: "FAILED", errorCode: "QA_MODEL_FAILED", uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "", citations: [] },
      ],
    });

    render(<QaWorkspace kbId={3001} />);
    await waitFor(() => expect(apiClient.listQaSessions).toHaveBeenCalled());
    fireEvent.change(screen.getByLabelText("研究问题"), { target: { value: "问题" } });
    fireEvent.click(screen.getByRole("button", { name: "发送问题" }));

    expect((await screen.findByRole("alert")).textContent).toContain("QA_MODEL_FAILED");
    expect(screen.getByRole("button", { name: "重新编辑问题" })).toBeTruthy();
  });
});
