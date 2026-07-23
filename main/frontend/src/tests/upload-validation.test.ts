import { describe, expect, it } from "vitest";
import { validatePdfFile } from "@/lib/upload-validation";

describe("FE-UNIT-002 upload validation", () => {
  it("accepts PDF files by content type", () => {
    expect(validatePdfFile({ name: "paper", type: "application/pdf", size: 1024 })).toBeNull();
  });

  it("accepts PDF files by extension when the type is empty or unreliable", () => {
    expect(validatePdfFile({ name: "paper.PDF", type: "", size: 1024 })).toBeNull();
    expect(validatePdfFile({ name: "paper.pdf", type: "application/octet-stream", size: 1024 })).toBeNull();
  });

  it("rejects non-PDF files", () => {
    expect(validatePdfFile({ name: "paper.docx", type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document", size: 1024 })).toBe("\u53ea\u80fd\u4e0a\u4f20 PDF \u6587\u4ef6");
  });

  it("rejects conflicting PDF names and MIME types", () => {
    expect(validatePdfFile({ name: "payload.exe", type: "application/pdf", size: 1024 })).toBe("\u53ea\u80fd\u4e0a\u4f20 PDF \u6587\u4ef6");
    expect(validatePdfFile({ name: "notes.pdf", type: "text/plain", size: 1024 })).toBe("\u53ea\u80fd\u4e0a\u4f20 PDF \u6587\u4ef6");
  });
});