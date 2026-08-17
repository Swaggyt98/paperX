// @vitest-environment jsdom

import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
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

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: unknown) => void;
  const promise = new Promise<T>((promiseResolve, promiseReject) => {
    resolve = promiseResolve;
    reject = promiseReject;
  });
  return { promise, resolve, reject };
}

function session(sessionId: number, title: string) {
  return { sessionId, knowledgeBaseId: 3001, title, createdAt: "2026-07-21T00:00:00Z", updatedAt: "2026-07-21T00:00:00Z" };
}

function userMessage(messageId: number, content: string) {
  return { messageId, role: "USER" as const, content, answerMode: null, evidenceLevel: null, status: "SUCCEEDED" as const, errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "", citations: [] };
}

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
      "/papers/4001?page=3&paragraphId=7001&citationId=6301",
    );
  });

  it("loads citation location only on request and keeps ownership errors visible", async () => {
    vi.spyOn(apiClient, "getCitation").mockRejectedValueOnce({ code: "CITE_FORBIDDEN" });
    render(<CitationCard citation={citation} />);

    expect(apiClient.getCitation).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "加载完整定位" }));
    expect(await screen.findByText("CITE_FORBIDDEN")).toBeTruthy();
  });

  it("renders a nullable location as unavailable instead of crashing", async () => {
    vi.spyOn(apiClient, "getCitation").mockResolvedValueOnce({
      citationId: 6301,
      quoteText: citation.quoteText,
      paperId: 4001,
      paperTitle: "attention.pdf",
      paragraphId: 7001,
      pageNo: 3,
      location: null,
    });
    render(<CitationCard citation={citation} />);

    fireEvent.click(screen.getByRole("button", { name: "加载完整定位" }));
    expect(await screen.findByText("该引用暂无精确位置")).toBeTruthy();
  });

  it("reports an available location without exposing raw coordinates", async () => {
    vi.spyOn(apiClient, "getCitation").mockResolvedValueOnce({
      citationId: 6301,
      quoteText: citation.quoteText,
      paperId: 4001,
      paperTitle: "attention.pdf",
      paragraphId: 7001,
      pageNo: 3,
      location: {
        pageNo: 3,
        pageBox: [0, 0, 600, 840],
        pageWidth: 600,
        pageHeight: 840,
        sourceRotation: 0,
        lineRects: [[72, 700, 320, 716]],
      },
    });
    render(<CitationCard citation={citation} />);

    fireEvent.click(screen.getByRole("button", { name: "加载完整定位" }));
    expect(await screen.findByText("已获取原文定位")).toBeTruthy();
    expect(screen.queryByText(/72, 700/)).toBeNull();
  });
});

describe("AnswerMessage", () => {
  it("renders safe GFM tables, evidence, uncertainty, and citations", () => {
    render(
      <AnswerMessage
        message={{
          messageId: 6202,
          role: "ASSISTANT",
          content: "## 依据\n\n| 方法 | 数据集 |\n| --- | --- |\n| Transformer | WMT |\n\n<span data-testid=\"unsafe-html\">不应作为 HTML</span>",
          answerMode: "table_compare",
          status: "SUCCEEDED",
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
    expect(screen.queryByTestId("unsafe-html")).toBeNull();
    expect(screen.getByText("MEDIUM · 中等证据")).toBeTruthy();
    expect(screen.getByText("当前知识库只包含一组实验结果。")).toBeTruthy();
  });

  it("does not render remote markdown links or images from model output", () => {
    render(
      <AnswerMessage
        message={{
          messageId: 6205,
          role: "ASSISTANT",
          content: "## 结论\n不要请求 [外部链接](https://tracker.example/a)。\n\n![远程图片](https://tracker.example/pixel.png)",
          answerMode: "concise",
          status: "SUCCEEDED",
          evidenceLevel: "LOW",
          uncertainty: null,
          missingEvidence: [],
          suggestedPaperDirections: [],
          createdAt: "2026-07-21T00:00:00Z",
          citations: [],
        }}
      />,
    );

    expect(screen.queryByRole("link", { name: "外部链接" })).toBeNull();
    expect(screen.queryByRole("img", { name: "远程图片" })).toBeNull();
    expect(screen.getByText("外部链接")).toBeTruthy();
    expect(screen.getByText("远程图片")).toBeTruthy();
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

  it("clears old messages when a newly selected session fails to load", async () => {
    vi.spyOn(apiClient, "listQaSessions").mockResolvedValueOnce({ list: [session(6101, "会话 A"), session(6102, "会话 B")], total: 2 });
    vi.spyOn(apiClient, "getQaSession")
      .mockResolvedValueOnce({ session: session(6101, "会话 A"), messages: [userMessage(6201, "A 的旧消息")] })
      .mockRejectedValueOnce(new ApiClientError(404, "QA_SESSION_NOT_FOUND", "missing"));

    render(<QaWorkspace kbId={3001} />);
    expect(await screen.findByText("A 的旧消息")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /会话 B/ }));

    expect((await screen.findByRole("alert")).textContent).toContain("QA_SESSION_NOT_FOUND");
    expect(screen.queryByText("A 的旧消息")).toBeNull();
  });

  it("ignores an older knowledge-base load without releasing the newer load guard", async () => {
    const oldLoad = deferred<{ session: ReturnType<typeof session>; messages: ReturnType<typeof userMessage>[] }>();
    const newLoad = deferred<{ session: ReturnType<typeof session>; messages: ReturnType<typeof userMessage>[] }>();
    vi.spyOn(apiClient, "listQaSessions")
      .mockResolvedValueOnce({ list: [session(6101, "旧知识库会话")], total: 1 })
      .mockResolvedValueOnce({ list: [session(7101, "新知识库会话")], total: 1 });
    vi.spyOn(apiClient, "getQaSession").mockReturnValueOnce(oldLoad.promise).mockReturnValueOnce(newLoad.promise);

    const { rerender } = render(<QaWorkspace kbId={3001} />);
    await screen.findByRole("button", { name: /旧知识库会话/ });
    rerender(<QaWorkspace kbId={3002} />);
    await screen.findByRole("button", { name: /新知识库会话/ });

    await act(async () => oldLoad.resolve({ session: session(6101, "旧知识库会话"), messages: [userMessage(6201, "过期消息")] }));
    expect((screen.getByLabelText("新会话标题") as HTMLInputElement).disabled).toBe(true);
    expect(screen.queryByText("过期消息")).toBeNull();

    await act(async () => newLoad.resolve({ session: session(7101, "新知识库会话"), messages: [userMessage(7201, "新消息")] }));
    expect(await screen.findByText("新消息")).toBeTruthy();
    expect((screen.getByLabelText("新会话标题") as HTMLInputElement).disabled).toBe(false);
  });

  it("keeps a newer workspace guarded when an obsolete selected-session load completes", async () => {
    const obsoleteLoad = deferred<{ session: ReturnType<typeof session>; messages: ReturnType<typeof userMessage>[] }>();
    const currentLoad = deferred<{ session: ReturnType<typeof session>; messages: ReturnType<typeof userMessage>[] }>();
    vi.spyOn(apiClient, "listQaSessions")
      .mockResolvedValueOnce({ list: [session(6101, "会话 A"), session(6102, "会话 B")], total: 2 })
      .mockResolvedValueOnce({ list: [session(7101, "新知识库会话")], total: 1 });
    vi.spyOn(apiClient, "getQaSession")
      .mockResolvedValueOnce({ session: session(6101, "会话 A"), messages: [] })
      .mockReturnValueOnce(obsoleteLoad.promise)
      .mockReturnValueOnce(currentLoad.promise);

    const { rerender } = render(<QaWorkspace kbId={3001} />);
    const sessionB = await screen.findByRole("button", { name: /会话 B/ });
    await waitFor(() => expect((sessionB as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(sessionB);
    await waitFor(() => expect(apiClient.getQaSession).toHaveBeenCalledTimes(2));

    rerender(<QaWorkspace kbId={3002} />);
    await screen.findByRole("button", { name: /新知识库会话/ });
    await waitFor(() => expect(apiClient.getQaSession).toHaveBeenCalledTimes(3));

    await act(async () => obsoleteLoad.resolve({ session: session(6102, "会话 B"), messages: [userMessage(6202, "过期消息")] }));
    expect((screen.getByLabelText("新会话标题") as HTMLInputElement).disabled).toBe(true);
    expect(screen.queryByText("过期消息")).toBeNull();

    await act(async () => currentLoad.resolve({ session: session(7101, "新知识库会话"), messages: [userMessage(7201, "新消息")] }));
    expect(await screen.findByText("新消息")).toBeTruthy();
  });

  it("does not add a session created for an obsolete knowledge base", async () => {
    const obsoleteCreate = deferred<{ sessionId: number }>();
    vi.spyOn(apiClient, "listQaSessions")
      .mockResolvedValueOnce({ list: [], total: 0 })
      .mockResolvedValueOnce({ list: [], total: 0 });
    vi.spyOn(apiClient, "createQaSession").mockReturnValueOnce(obsoleteCreate.promise);

    const { rerender } = render(<QaWorkspace kbId={3001} />);
    const title = screen.getByLabelText("新会话标题") as HTMLInputElement;
    await waitFor(() => expect(title.disabled).toBe(false));
    fireEvent.change(title, { target: { value: "旧知识库创建" } });
    fireEvent.click(screen.getByRole("button", { name: "新建会话" }));
    await waitFor(() => expect(apiClient.createQaSession).toHaveBeenCalledTimes(1));

    rerender(<QaWorkspace kbId={3002} />);
    await waitFor(() => expect(apiClient.listQaSessions).toHaveBeenCalledTimes(2));
    await act(async () => obsoleteCreate.resolve({ sessionId: 6101 }));

    expect(screen.queryByRole("button", { name: /旧知识库创建/ })).toBeNull();
    expect(screen.queryByText("Session 6101")).toBeNull();
  });

  it("does not show a rejected create error in a newer knowledge base", async () => {
    const obsoleteCreate = deferred<{ sessionId: number }>();
    vi.spyOn(apiClient, "listQaSessions")
      .mockResolvedValueOnce({ list: [], total: 0 })
      .mockResolvedValueOnce({ list: [], total: 0 });
    vi.spyOn(apiClient, "createQaSession").mockReturnValueOnce(obsoleteCreate.promise);

    const { rerender } = render(<QaWorkspace kbId={3001} />);
    const title = screen.getByLabelText("新会话标题") as HTMLInputElement;
    await waitFor(() => expect(title.disabled).toBe(false));
    fireEvent.change(title, { target: { value: "旧知识库创建" } });
    fireEvent.click(screen.getByRole("button", { name: "新建会话" }));
    await waitFor(() => expect(apiClient.createQaSession).toHaveBeenCalledTimes(1));

    rerender(<QaWorkspace kbId={3002} />);
    await waitFor(() => expect(apiClient.listQaSessions).toHaveBeenCalledTimes(2));
    await act(async () => obsoleteCreate.reject(new ApiClientError(403, "OLD_KB_FORBIDDEN", "forbidden")));

    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("does not show a send error when the knowledge base changes during failure reload", async () => {
    const obsoleteReload = deferred<{ session: ReturnType<typeof session>; messages: ReturnType<typeof userMessage>[] }>();
    vi.spyOn(apiClient, "listQaSessions")
      .mockResolvedValueOnce({ list: [], total: 0 })
      .mockResolvedValueOnce({ list: [], total: 0 });
    vi.spyOn(apiClient, "createQaSession").mockResolvedValueOnce({ sessionId: 6101 });
    vi.spyOn(apiClient, "sendQaMessage").mockRejectedValueOnce(new ApiClientError(502, "OLD_QA_MODEL_FAILED", "failed"));
    vi.spyOn(apiClient, "getQaSession").mockReturnValueOnce(obsoleteReload.promise);

    const { rerender } = render(<QaWorkspace kbId={3001} />);
    await waitFor(() => expect((screen.getByLabelText("研究问题") as HTMLTextAreaElement).disabled).toBe(false));
    fireEvent.change(screen.getByLabelText("研究问题"), { target: { value: "旧知识库问题" } });
    fireEvent.click(screen.getByRole("button", { name: "发送问题" }));
    await waitFor(() => expect(apiClient.getQaSession).toHaveBeenCalledTimes(1));

    rerender(<QaWorkspace kbId={3002} />);
    await waitFor(() => expect(apiClient.listQaSessions).toHaveBeenCalledTimes(2));
    await act(async () => obsoleteReload.resolve({ session: session(6101, "旧会话"), messages: [] }));

    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("allows only one first-session creation across same-tick duplicate submits", async () => {
    const create = deferred<{ sessionId: number }>();
    vi.spyOn(apiClient, "listQaSessions").mockResolvedValueOnce({ list: [], total: 0 });
    vi.spyOn(apiClient, "createQaSession").mockReturnValue(create.promise);
    vi.spyOn(apiClient, "sendQaMessage").mockResolvedValue({ messageId: 6202, status: "REFUSED", answer: "证据不足", citations: [], evidenceLevel: null, retrievedPapers: [], uncertainty: null, errorCode: "QA_EVIDENCE_NOT_FOUND", missingEvidence: [], suggestedPaperDirections: [] });
    vi.spyOn(apiClient, "getQaSession").mockResolvedValue({ session: session(6101, "首次问题"), messages: [] });

    const { container } = render(<QaWorkspace kbId={3001} />);
    await waitFor(() => expect(apiClient.listQaSessions).toHaveBeenCalled());
    fireEvent.change(screen.getByLabelText("研究问题"), { target: { value: "首次问题" } });
    const composer = container.querySelector(".qa-composer") as HTMLFormElement;
    act(() => {
      fireEvent.submit(composer);
      fireEvent.submit(composer);
    });

    expect(apiClient.createQaSession).toHaveBeenCalledTimes(1);
    await act(async () => create.resolve({ sessionId: 6101 }));
  });

  it("disables session mutations and switching while a question is sending", async () => {
    const send = deferred<never>();
    vi.spyOn(apiClient, "listQaSessions").mockResolvedValueOnce({ list: [session(6101, "会话 A"), session(6102, "会话 B")], total: 2 });
    vi.spyOn(apiClient, "getQaSession").mockResolvedValueOnce({ session: session(6101, "会话 A"), messages: [] });
    vi.spyOn(apiClient, "sendQaMessage").mockReturnValue(send.promise);

    render(<QaWorkspace kbId={3001} />);
    await screen.findByRole("button", { name: /会话 B/ });
    fireEvent.change(screen.getByLabelText("研究问题"), { target: { value: "正在发送的问题" } });
    fireEvent.click(screen.getByRole("button", { name: "发送问题" }));

    await waitFor(() => expect(apiClient.sendQaMessage).toHaveBeenCalledTimes(1));
    expect((screen.getByLabelText("新会话标题") as HTMLInputElement).disabled).toBe(true);
    expect((screen.getByRole("button", { name: "新建会话" }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole("button", { name: /会话 B/ }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("moves the answered session to the top after sending a message", async () => {
    vi.spyOn(apiClient, "listQaSessions").mockResolvedValueOnce({
      list: [session(6102, "最近会话"), session(6101, "旧会话")],
      total: 2,
    });
    vi.spyOn(apiClient, "getQaSession")
      .mockResolvedValueOnce({ session: session(6102, "最近会话"), messages: [] })
      .mockResolvedValueOnce({ session: session(6101, "旧会话"), messages: [] })
      .mockResolvedValueOnce({
        session: { ...session(6101, "旧会话"), updatedAt: "2026-07-21T03:00:00Z" },
        messages: [userMessage(6201, "已回答的问题")],
      });
    vi.spyOn(apiClient, "sendQaMessage").mockResolvedValueOnce({
      messageId: 6202,
      status: "REFUSED",
      answer: "证据不足",
      citations: [],
      evidenceLevel: null,
      retrievedPapers: [],
      uncertainty: null,
      errorCode: "QA_EVIDENCE_NOT_FOUND",
      missingEvidence: [],
      suggestedPaperDirections: [],
    });

    const { container } = render(<QaWorkspace kbId={3001} />);
    await screen.findByRole("button", { name: /旧会话/ });
    fireEvent.click(screen.getByRole("button", { name: /旧会话/ }));
    await waitFor(() => expect(apiClient.getQaSession).toHaveBeenCalledTimes(2));
    fireEvent.change(screen.getByLabelText("研究问题"), { target: { value: "旧会话的新问题" } });
    fireEvent.click(screen.getByRole("button", { name: "发送问题" }));
    await screen.findByText("已回答的问题");

    const titles = Array.from(container.querySelectorAll(".qa-session-title")).map((item) => item.textContent);
    expect(titles).toEqual(["旧会话", "最近会话"]);
  });

  it("preserves a manual session title when creation fails", async () => {
    vi.spyOn(apiClient, "listQaSessions").mockResolvedValueOnce({ list: [], total: 0 });
    vi.spyOn(apiClient, "createQaSession").mockRejectedValueOnce(new ApiClientError(403, "KB_FORBIDDEN", "forbidden"));

    render(<QaWorkspace kbId={3001} />);
    const input = screen.getByLabelText("新会话标题") as HTMLInputElement;
    await waitFor(() => expect(input.disabled).toBe(false));
    fireEvent.change(input, { target: { value: "保留这个标题" } });
    fireEvent.click(screen.getByRole("button", { name: "新建会话" }));

    expect((await screen.findByRole("alert")).textContent).toContain("KB_FORBIDDEN");
    expect(input.value).toBe("保留这个标题");
  });
});
