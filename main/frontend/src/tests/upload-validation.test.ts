import { describe, expect, it } from "vitest";
import { validatePdfFile } from "@/lib/upload-validation";

describe("FE-UNIT-002 upload validation", () => {
  it("accepts PDF files by content type", () => {
    expect(validatePdfFile({ name: "paper", type: "application/pdf" })).toBeNull();
  });

  it("accepts PDF files by extension when the type is empty or unreliable", () => {
    expect(validatePdfFile({ name: "paper.PDF", type: "" })).toBeNull();
    expect(validatePdfFile({ name: "paper.pdf", type: "application/octet-stream" })).toBeNull();
  });

  it("rejects non-PDF files", () => {
    expect(validatePdfFile({ name: "paper.docx", type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document" })).toBe("只能上传 PDF 文件");
  });

  it("rejects conflicting PDF names and MIME types", () => {
    expect(validatePdfFile({ name: "payload.exe", type: "application/pdf" })).toBe("只能上传 PDF 文件");
    expect(validatePdfFile({ name: "notes.pdf", type: "text/plain" })).toBe("只能上传 PDF 文件");
  });
});
