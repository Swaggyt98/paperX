import { afterEach, describe, expect, it, vi } from "vitest";
import { apiClient, ApiClientError } from "@/lib/api";
import { getAccessToken, setAccessToken, type StorageLike } from "@/lib/auth";

const pdfFile = { name: "paper.pdf", type: "application/pdf" } as File;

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
});

describe("apiClient.uploadPaper", () => {
  it("rejects a non-PDF before sending the upload", async () => {
    await expect(
      apiClient.uploadPaper("kb-1", { name: "paper.docx", type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document" } as File, true),
    ).rejects.toMatchObject<ApiClientError>({
      status: 400,
      code: "PAPER_TYPE_INVALID",
      message: "只能上传 PDF 文件",
    });
  });

  it("requires copyright confirmation before sending the upload", async () => {
    await expect(apiClient.uploadPaper("kb-1", pdfFile, false)).rejects.toMatchObject<ApiClientError>({
      status: 400,
      code: "PAPER_COPYRIGHT_REQUIRED",
      message: "请先确认版权声明",
    });
  });

  it("rejects files with conflicting PDF names and MIME types before sending the upload", async () => {
    await expect(apiClient.uploadPaper("kb-1", { name: "payload.exe", type: "application/pdf" } as File, true)).rejects.toMatchObject<ApiClientError>({
      status: 400,
      code: "PAPER_TYPE_INVALID",
    });
    await expect(apiClient.uploadPaper("kb-1", { name: "notes.pdf", type: "text/plain" } as File, true)).rejects.toMatchObject<ApiClientError>({
      status: 400,
      code: "PAPER_TYPE_INVALID",
    });
  });
});

describe("apiClient authentication", () => {
  it("keeps a newer token when an older request later receives a 401", async () => {
    const storage = createMemoryStorage();
    const dispatchEvent = vi.fn();
    let resolveResponse: (response: Response) => void;

    vi.stubGlobal("window", { localStorage: storage, dispatchEvent });
    vi.stubGlobal(
      "fetch",
      vi.fn(
        () =>
          new Promise<Response>((resolve) => {
            resolveResponse = resolve;
          }),
      ),
    );
    setAccessToken("old-token", storage);

    const request = apiClient.listKnowledgeBases();
    setAccessToken("new-token", storage);
    resolveResponse!(new Response(JSON.stringify({ code: "AUTH_TOKEN_EXPIRED" }), { status: 401 }));

    await expect(request).rejects.toMatchObject<ApiClientError>({ status: 401, code: "AUTH_TOKEN_EXPIRED" });
    expect(getAccessToken(storage)).toBe("new-token");
    expect(dispatchEvent).not.toHaveBeenCalled();
  });
});
