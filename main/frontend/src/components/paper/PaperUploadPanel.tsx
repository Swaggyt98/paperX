"use client";

import { FormEvent, useRef, useState } from "react";
import { validatePdfFile } from "@/lib/upload-validation";

type PaperUploadPanelProps = {
  onUpload: (file: File, copyrightConfirmed: boolean) => Promise<void>;
};

export function PaperUploadPanel({ onUpload }: PaperUploadPanelProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [copyrightConfirmed, setCopyrightConfirmed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  function handleFileChange(selectedFile: File | null) {
    setFile(selectedFile);
    setError(selectedFile ? validatePdfFile(selectedFile) : null);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    if (!file) {
      setError("请选择 PDF 文件");
      return;
    }

    const fileError = validatePdfFile(file);
    if (fileError) {
      setError(fileError);
      return;
    }

    if (!copyrightConfirmed) {
      setError("请先确认版权声明");
      return;
    }

    setSubmitting(true);
    try {
      await onUpload(file, copyrightConfirmed);
      setFile(null);
      setCopyrightConfirmed(false);
      if (fileInputRef.current) {
        fileInputRef.current.value = "";
      }
    } catch {
      // The page displays the stable backend error code while the panel keeps retry state.
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form className="panel upload-panel form-grid" onSubmit={handleSubmit}>
      <h2>上传 PDF</h2>
      <label>
        选择 PDF
        <input
          ref={fileInputRef}
          className="input"
          type="file"
          accept="application/pdf,.pdf"
          onChange={(event) => handleFileChange(event.target.files?.[0] ?? null)}
        />
      </label>
      <label>
        <input
          type="checkbox"
          checked={copyrightConfirmed}
          onChange={(event) => setCopyrightConfirmed(event.target.checked)}
        />
        我确认有权上传并解析该 PDF
      </label>
      {error ? <p className="error-text">{error}</p> : null}
      <button className="button" type="submit" disabled={submitting}>
        {submitting ? "上传中" : "上传 PDF"}
      </button>
    </form>
  );
}
