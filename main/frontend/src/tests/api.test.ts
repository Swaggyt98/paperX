import { afterEach, describe, expect, it, vi } from "vitest";
import { apiClient, ApiClientError } from "@/lib/api";
import type { PdfLocation } from "@/types";
import * as auth from "@/lib/auth";
import { getAccessToken, getRefreshToken, setAccessToken, setRefreshToken, type StorageLike } from "@/lib/auth";

const pdfFile = { name: "paper.pdf", type: "application/pdf" } as File;

function jwtWithExp(exp: number): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString("base64url");
  return `${encode({ alg: "HS256", typ: "JWT" })}.${encode({ exp })}.signature`;
}

function createMemoryStorage(): StorageLike {
  const values = new Map<string, string>();

  return {
    getItem(key) {
      return values.get(key) ?? null;
    },
    setItem(key, value) {
      values.set(key, value);
    },
    removeItem(key) {
      values.delete(key);
    },
  };
}

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("apiClient.getPaperPdfSource", () => {
  it("provides the authenticated PDF.js document source", () => {
    const location: PdfLocation = {
      pageNo: 3,
      pageBox: [0, 0, 601, 839],
      pageWidth: 601,
      pageHeight: 839,
      sourceRotation: 0,
      lineRects: [[72, 700, 300, 714], [72, 682, 250, 696]],
    };
    vi.spyOn(auth, "getAccessToken").mockReturnValue("access-token");

    expect(location.lineRects).toHaveLength(2);
    expect(apiClient.getPaperPdfSource(4001)).toEqual({
      url: "/api/v1/papers/4001/file",
      httpHeaders: { Authorization: "Bearer access-token" },
      withCredentials: false,
    });
  });
});

describe("apiClient.uploadPaper", () => {
  it("refreshes the token and retries when upload receives 401", async () => {
    const storage = createMemoryStorage();
    const dispatchEvent = vi.fn();
    const fetch = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ code: "AUTH_UNAUTHORIZED" }), { status: 401 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        accessToken: "new-access-token",
        refreshToken: "new-refresh-token",
        userProfile: { id: 1001, username: "demo", roles: ["USER"], paidEnabled: true },
      }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ paperId: 4001, parseTaskId: 5001, status: "PROCESSING" }), { status: 200 }));

    vi.stubGlobal("window", { localStorage: storage, dispatchEvent });
    vi.stubGlobal("fetch", fetch);
    setAccessToken("stale-access-token", storage);
    setRefreshToken("refresh-token", storage);

    await expect(apiClient.uploadPaper("kb-1", pdfFile, true)).resolves.toMatchObject({ status: "PROCESSING" });
    expect(fetch).toHaveBeenCalledTimes(3);
    expect(fetch.mock.calls[0][0]).toBe("http://127.0.0.1:8080/api/v1/knowledge-bases/kb-1/papers");
    expect(fetch.mock.calls[0][1]?.headers.get("Authorization")).toBe("Bearer stale-access-token");
    expect(fetch.mock.calls[2][1]?.headers.get("Authorization")).toBe("Bearer new-access-token");
    expect(getAccessToken(storage)).toBe("new-access-token");
    expect(dispatchEvent).not.toHaveBeenCalled();
  });
  it("rejects a non-PDF before sending the upload", async () => {
    await expect(
      apiClient.uploadPaper("kb-1", { name: "paper.docx", type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document" } as File, true),
    ).rejects.toMatchObject({
      status: 400,
      code: "PAPER_TYPE_INVALID",
      message: "只能上传 PDF 文件",
    });
  });

  it("requires copyright confirmation before sending the upload", async () => {
    await expect(apiClient.uploadPaper("kb-1", pdfFile, false)).rejects.toMatchObject({
      status: 400,
      code: "PAPER_COPYRIGHT_REQUIRED",
      message: "请先确认版权声明",
    });
  });

  it("rejects files with conflicting PDF names and MIME types before sending the upload", async () => {
    await expect(apiClient.uploadPaper("kb-1", { name: "payload.exe", type: "application/pdf" } as File, true)).rejects.toMatchObject({
      status: 400,
      code: "PAPER_TYPE_INVALID",
    });
    await expect(apiClient.uploadPaper("kb-1", { name: "notes.pdf", type: "text/plain" } as File, true)).rejects.toMatchObject({
      status: 400,
      code: "PAPER_TYPE_INVALID",
    });
  });
});

describe("apiClient.getPaperDetail", () => {
  it("loads a paper detail with parsed paragraphs", async () => {
    const fetch = vi.fn(async () =>
      new Response(
        JSON.stringify({
          paper: {
            id: 4001,
            originalFilename: "attention.pdf",
            status: "PARSED",
            pageCount: 2,
          },
          paragraphs: [{ id: 1, pageNo: 1, paragraphIndex: 0, text: "First parsed paragraph." }],
        }),
        { status: 200 },
      ),
    );

    vi.stubGlobal("fetch", fetch);

    await expect(apiClient.getPaperDetail(4001)).resolves.toMatchObject({
      paper: { id: 4001, pageCount: 2 },
      paragraphs: [{ pageNo: 1, text: "First parsed paragraph." }],
    });
    expect((fetch.mock.calls as unknown[][])[0]?.[0]).toBe("/api/v1/papers/4001");
  });
});

describe("apiClient QA contracts", () => {
  it("creates and lists sessions with the exact backend paths", async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ sessionId: 6101 }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ list: [], total: 0 }), { status: 200 }));
    vi.stubGlobal("fetch", fetch);

    await expect(apiClient.createQaSession(3001, "Transformer 方法比较")).resolves.toEqual({ sessionId: 6101 });
    await expect(apiClient.listQaSessions(3001)).resolves.toEqual({ list: [], total: 0 });

    expect(fetch.mock.calls[0][0]).toBe("/api/v1/knowledge-bases/3001/qa/sessions");
    expect(fetch.mock.calls[0][1]).toEqual(expect.objectContaining({ method: "POST" }));
    expect(JSON.parse(String(fetch.mock.calls[0][1]?.body))).toEqual({ title: "Transformer 方法比较" });
    expect(fetch.mock.calls[1][0]).toBe("/api/v1/knowledge-bases/3001/qa/sessions");
  });

  it("loads a session, forwards answerMode casing, and gets citation detail", async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ session: { sessionId: 6101 }, messages: [] }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ messageId: 6202, status: "ANSWERED" }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ citationId: 6301, location: null }), { status: 200 }));
    vi.stubGlobal("fetch", fetch);

    await apiClient.getQaSession(6101);
    await apiClient.sendQaMessage(6101, {
      question: "这些论文使用了哪些数据集？",
      answerMode: "table_compare",
    });
    await apiClient.getCitation(6301);

    expect(fetch.mock.calls[0][0]).toBe("/api/v1/qa/sessions/6101");
    expect(fetch.mock.calls[1][0]).toBe("/api/v1/qa/sessions/6101/messages");
    expect(JSON.parse(String(fetch.mock.calls[1][1]?.body))).toEqual({
      question: "这些论文使用了哪些数据集？",
      answerMode: "table_compare",
    });
    expect(fetch.mock.calls[2][0]).toBe("/api/v1/citations/6301");
  });
});

describe("apiClient authentication", () => {
  it("refreshes an expired access token before sending the original request", async () => {
    const storage = createMemoryStorage();
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            accessToken: "new-access-token",
            refreshToken: "new-refresh-token",
            userProfile: { id: 1001, username: "demo", roles: ["USER"], paidEnabled: true },
          }),
          { status: 200 },
        ),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ paperId: 4001, parseTaskId: 5001, status: "PROCESSING" }), { status: 200 }));

    vi.stubGlobal("window", { localStorage: storage, dispatchEvent: vi.fn() });
    vi.stubGlobal("fetch", fetch);
    setAccessToken(jwtWithExp(1), storage);
    setRefreshToken("refresh-token", storage);

    await expect(apiClient.uploadPaper("3015", pdfFile, true)).resolves.toMatchObject({ status: "PROCESSING" });
    expect(fetch.mock.calls[0][0]).toBe("/api/v1/auth/refresh");
    expect(fetch.mock.calls[1][0]).toBe("http://127.0.0.1:8080/api/v1/knowledge-bases/3015/papers");
    expect(fetch.mock.calls[1][1]?.headers.get("Authorization")).toBe("Bearer new-access-token");
  });

  it("refreshes an expired access token and retries the request once", async () => {
    const storage = createMemoryStorage();
    const dispatchEvent = vi.fn();
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ code: "AUTH_UNAUTHORIZED" }), { status: 401 }))
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            accessToken: "new-access-token",
            refreshToken: "new-refresh-token",
            userProfile: { id: 1001, username: "demo", roles: ["USER"], paidEnabled: true },
          }),
          { status: 200 },
        ),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ list: [], total: 0 }), { status: 200 }));

    vi.stubGlobal("window", { localStorage: storage, dispatchEvent });
    vi.stubGlobal("fetch", fetch);
    setAccessToken("expired-access-token", storage);
    setRefreshToken("refresh-token", storage);

    await expect(apiClient.listKnowledgeBases()).resolves.toEqual({ list: [], total: 0 });
    expect(getAccessToken(storage)).toBe("new-access-token");
    expect(getRefreshToken(storage)).toBe("new-refresh-token");
    expect(dispatchEvent).not.toHaveBeenCalled();
    expect(fetch).toHaveBeenCalledTimes(3);
  });

  it("does not redirect when a request without a token receives a 401", async () => {
    const storage = createMemoryStorage();
    const dispatchEvent = vi.fn();

    vi.stubGlobal("window", { localStorage: storage, dispatchEvent });
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => new Response(JSON.stringify({ code: "AUTH_UNAUTHORIZED" }), { status: 401 })),
    );

    await expect(apiClient.listKnowledgeBases()).rejects.toMatchObject({
      status: 401,
      code: "AUTH_UNAUTHORIZED",
    });
    expect(getAccessToken(storage)).toBeNull();
    expect(dispatchEvent).not.toHaveBeenCalled();
  });

  it("retries with a newer token when an older request later receives a 401", async () => {
    const storage = createMemoryStorage();
    const dispatchEvent = vi.fn();
    let resolveResponse: (response: Response) => void;
    const fetch = vi.fn((url: string, init?: RequestInit) => {
      if (url === "/api/v1/knowledge-bases" && fetch.mock.calls.length === 1) {
        return new Promise<Response>((resolve) => {
          resolveResponse = resolve;
        });
      }

      return Promise.resolve(new Response(JSON.stringify({ list: [], total: 0 }), { status: 200 }));
    });

    vi.stubGlobal("window", { localStorage: storage, dispatchEvent });
    vi.stubGlobal("fetch", fetch);
    setAccessToken("old-token", storage);

    const request = apiClient.listKnowledgeBases();
    setAccessToken("new-token", storage);
    resolveResponse!(new Response(JSON.stringify({ code: "AUTH_TOKEN_EXPIRED" }), { status: 401 }));

    await expect(request).resolves.toEqual({ list: [], total: 0 });
    expect(getAccessToken(storage)).toBe("new-token");
    expect(fetch).toHaveBeenCalledTimes(2);
    expect(new Headers(((fetch.mock.calls as unknown[][])[1]?.[1] as RequestInit | undefined)?.headers).get("Authorization")).toBe("Bearer new-token");
    expect(dispatchEvent).not.toHaveBeenCalled();
  });
});

describe("apiClient.getKnowledgeBaseStats", () => {
  it("hits the /stats endpoint and parses the dashboard counters", async () => {
    const fetch = vi.fn(async () =>
      new Response(
        JSON.stringify({
          papersTotal: 12,
          papersParsed: 9,
          papersParsing: 2,
          papersFailed: 1,
          parseSuccessRate: 0.75,
          qaSessionsTotal: 4,
          retrievalHits7d: 17,
          citationHitRate7d: 0.6,
        }),
        { status: 200 },
      ),
    );
    vi.stubGlobal("fetch", fetch);

    await expect(apiClient.getKnowledgeBaseStats(3001)).resolves.toEqual({
      papersTotal: 12,
      papersParsed: 9,
      papersParsing: 2,
      papersFailed: 1,
      parseSuccessRate: 0.75,
      qaSessionsTotal: 4,
      retrievalHits7d: 17,
      citationHitRate7d: 0.6,
    });
    expect((fetch.mock.calls as unknown[][])[0]?.[0]).toBe("/api/v1/knowledge-bases/3001/stats");
  });

  it("surfaces backend errors with the original status code", async () => {
    const fetch = vi.fn(async () =>
      new Response(JSON.stringify({ code: "KB_FORBIDDEN" }), { status: 403 }),
    );
    vi.stubGlobal("fetch", fetch);

    await expect(apiClient.getKnowledgeBaseStats(3001)).rejects.toMatchObject({
      status: 403,
      code: "KB_FORBIDDEN",
    });
  });
});
