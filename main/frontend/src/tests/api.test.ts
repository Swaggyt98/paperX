import { describe, expect, it } from "vitest";
import { apiClient, ApiClientError } from "@/lib/api";

const pdfFile = { name: "paper.pdf", type: "application/pdf" } as File;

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
