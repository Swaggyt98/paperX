"use client";

import { FormEvent, useRef, useState } from "react";
import { validateMultiFiles } from "@/lib/upload-validation";

type FileEntry = { file: File; status: "pending" | "uploading" | "done" | "failed"; error?: string };

type PaperUploadPanelProps = {
  onUpload: (file: File, copyrightConfirmed: boolean) => Promise<void>;
  onUploadComplete: () => void;
};

export function PaperUploadPanel({ onUpload, onUploadComplete }: PaperUploadPanelProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [entries, setEntries] = useState<FileEntry[]>([]);
  const [copyrightConfirmed, setCopyrightConfirmed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function handleFiles(files: FileList | null) {
    setError(null);
    if (!files || files.length === 0) { setEntries([]); return; }
    const fileArray = Array.from(files);
    const validationError = validateMultiFiles(fileArray);
    if (validationError) { setError(validationError); setEntries([]); return; }
    setEntries(fileArray.map((file) => ({ file, status: "pending" })));
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (entries.length === 0) { setError("请选择 PDF 文件"); return; }
    if (!copyrightConfirmed) { setError("请先确认版权声明"); return; }
    setBusy(true);
    const updated = [...entries];
    let hasFailure = false;
    for (let i = 0; i < updated.length; i++) {
      if (updated[i].status === "done") continue;
      updated[i] = { ...updated[i], status: "uploading" };
      setEntries([...updated]);
      try {
        await onUpload(updated[i].file, copyrightConfirmed);
        updated[i] = { ...updated[i], status: "done" };
      } catch {
        updated[i] = { ...updated[i], status: "failed", error: "上传失败" };
        hasFailure = true;
      }
      setEntries([...updated]);
    }
    setBusy(false);
    if (!hasFailure) {
      setEntries([]);
      setCopyrightConfirmed(false);
      if (fileInputRef.current) fileInputRef.current.value = "";
      onUploadComplete();
    }
  }

  function removeEntry(index: number) {
    setEntries((prev) => prev.filter((_, i) => i !== index));
    setError(null);
  }

  const done = entries.filter((e) => e.status === "done").length;
  const failed = entries.filter((e) => e.status === "failed").length;

  return (
    <form className="panel upload-panel form-grid" onSubmit={handleSubmit}>
      <h2>上传 PDF</h2>
      <label>
        选择 PDF（支持多选）
        <input
          ref={fileInputRef}
          className="input"
          type="file"
          multiple
          accept="application/pdf,.pdf"
          disabled={busy}
          onChange={(event) => handleFiles(event.target.files)}
        />
      </label>

      {entries.length > 0 ? (
        <div className="upload-file-table">
          {entries.map((entry, index) => (
            <div key={index} className={"upload-file-row upload-file-" + entry.status}>
              <span className="upload-file-name">{entry.file.name}</span>
              <span className="upload-file-size">{(entry.file.size / (1024 * 1024)).toFixed(2)} MB</span>
              <span className={"upload-file-tag upload-file-tag-" + entry.status}>
                {entry.status === "pending" ? "等待上传"
                  : entry.status === "uploading" ? "上传中…"
                  : entry.status === "done" ? "✓ 完成"
                  : entry.error}
              </span>
              <span>
                {!busy ? (
                  <button type="button" className="upload-file-remove" onClick={() => removeEntry(index)} aria-label="移除">
                    <svg width="14" height="14" viewBox="0 0 14 14" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round">
                      <line x1="2" y1="2" x2="12" y2="12" /><line x1="12" y1="2" x2="2" y2="12" />
                    </svg>
                  </button>
                ) : null}
              </span>
            </div>
          ))}
          {done + failed > 0 ? (
            <div className="upload-file-summary">
              共 {entries.length} 个 · 已完成 {done} · 失败 {failed}
            </div>
          ) : null}
        </div>
      ) : null}

      <label style={{ display: "flex", alignItems: "center", gap: 8, cursor: "pointer", fontSize: 14, fontWeight: 500 }}>
        <input type="checkbox" checked={copyrightConfirmed} disabled={busy} onChange={(event) => setCopyrightConfirmed(event.target.checked)} style={{ margin: 0, width: 16, height: 16, accentColor: "var(--annotation)", flexShrink: 0 }} />
        我确认有权上传并解析这些 PDF
      </label>
      {error ? <p className="error-text">{error}</p> : null}
      <button className="button" type="submit" disabled={busy || entries.length === 0}>
        {busy ? "上传中 (" + done + "/" + entries.length + ")…" : "上传 PDF" + (entries.length > 1 ? " (" + entries.length + " 个)" : "")}
      </button>
    </form>
  );
}
