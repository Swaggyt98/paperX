"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { Id } from "@/types";

type PdfPreviewPanelProps = {
  paperId: Id;
  filename: string;
  targetPageNo?: number | null;
};

export function PdfPreviewPanel({ paperId, filename, targetPageNo }: PdfPreviewPanelProps) {
  const [url, setUrl] = useState<string | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    let objectUrl: string | null = null;
    setUrl(null);
    setErrorCode(null);

    apiClient
      .getPaperFileBlob(paperId)
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(blob);
        setUrl(`${objectUrl}${targetPageNo ? `#page=${targetPageNo}` : ""}`);
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorCode(error instanceof ApiClientError ? error.code : "PDF_PREVIEW_LOAD_FAILED");
        }
      });

    return () => {
      cancelled = true;
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [paperId, targetPageNo]);

  if (errorCode) {
    return (
      <section className="pdf-preview-panel pdf-preview-empty" aria-label="PDF 预览">
        <span className="eyebrow">PDF PREVIEW</span>
        <h2>PDF 预览暂不可用</h2>
        <p className="error-text">{errorCode}</p>
      </section>
    );
  }

  if (!url) {
    return (
      <section className="pdf-preview-panel pdf-preview-empty" aria-label="PDF 预览">
        <span className="eyebrow">PDF PREVIEW</span>
        <h2>正在加载 PDF 预览</h2>
        <p>{filename}</p>
      </section>
    );
  }

  return (
    <section className="pdf-preview-panel" aria-label="PDF 预览">
      <iframe title={`${filename} PDF 预览`} src={url} />
    </section>
  );
}
