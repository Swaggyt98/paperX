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
    event.preventDefault(); setError(null);
    if (entries.length === 0) { setError("请选择 PDF 文件"); return; }
    if (!copyrightConfirmed) { setError("请先确认版权声明"); return; }
    setBusy(true);
    const updated = [...entries]; let hasFailure = false;
    for (let i = 0; i < updated.length; i++) {
      if (updated[i].status === "done") continue;
      updated[i] = { ...updated[i], status: "uploading" }; setEntries([...updated]);
      try { await onUpload(updated[i].file, copyrightConfirmed); updated[i] = { ...updated[i], status: "done" }; }
      catch { updated[i] = { ...updated[i], status: "failed", error: "上传失败" }; hasFailure = true; }
      setEntries([...updated]);
    }
    setBusy(false);
    if (!hasFailure) { setEntries([]); setCopyrightConfirmed(false); if (fileInputRef.current) fileInputRef.current.value = ""; onUploadComplete(); }
  }

  function removeEntry(index: number) { setEntries((prev) => prev.filter((_, i) => i !== index)); setError(null); }

  const done = entries.filter((e) => e.status === "done").length;
  const failed = entries.filter((e) => e.status === "failed").length;

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-3">
      {/* Upload trigger button - matches mockup style */}
      {entries.length === 0 ? <button type="button" onClick={() => fileInputRef.current?.click()} disabled={busy} className="flex w-full items-center justify-center gap-1.5 rounded-md border border-dashed border-brand bg-brand-soft py-2 text-[13px] font-medium text-brand transition-colors hover:bg-brand/10">
        <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" y1="3" x2="12" y2="15"/></svg>
        上传 PDF
      </button> : null}
      <input ref={fileInputRef} aria-label="选择 PDF" type="file" multiple accept="application/pdf,.pdf" disabled={busy} onChange={(event) => handleFiles(event.target.files)} className="hidden" />

      {entries.length > 0 ? (
        <div className="rounded-md border border-border bg-bg overflow-hidden text-xs">
          {entries.map((entry, index) => (
            <div key={index} className={"flex items-center gap-3 border-b border-border/50 px-3 py-2 last:border-b-0 " + (entry.status === "done" ? "opacity-55" : "")}>
              <span className="min-w-0 flex-1 truncate font-medium">{entry.file.name}</span>
              <span className="shrink-0 text-text-muted text-right w-16">{(entry.file.size / (1024 * 1024)).toFixed(2)} MB</span>
              <span className={"shrink-0 text-center w-16 font-bold " + (entry.status === "pending" ? "text-warning" : entry.status === "uploading" ? "text-brand" : entry.status === "done" ? "text-success" : "text-danger")}>
                {entry.status === "pending" ? "等待上传" : entry.status === "uploading" ? "上传中…" : entry.status === "done" ? "✓ 完成" : entry.error}
              </span>
              {!busy ? (
                <button type="button" onClick={() => removeEntry(index)} className="flex h-7 w-7 items-center justify-center rounded text-text-muted hover:bg-danger/10 hover:text-danger transition-colors" aria-label="移除">
                  <svg width="12" height="12" viewBox="0 0 14 14" fill="none" stroke="currentColor" strokeWidth="1.5"><line x1="2" y1="2" x2="12" y2="12" /><line x1="12" y1="2" x2="2" y2="12" /></svg>
                </button>
              ) : <span className="w-7" />}
            </div>
          ))}
          {done + failed > 0 ? (
            <div className="border-t border-border px-3 py-2 text-text-muted">共 {entries.length} 个 · 已完成 {done} · 失败 {failed}</div>
          ) : null}
        </div>
      ) : null}

      {entries.length > 0 ? <label className="flex items-center gap-2 text-[13px] font-medium text-text cursor-pointer">
        <input type="checkbox" checked={copyrightConfirmed} disabled={busy} onChange={(event) => setCopyrightConfirmed(event.target.checked)} className="w-4 h-4 accent-brand shrink-0" />
        我确认有权上传并解析该 PDF
      </label> : null}
      {error ? <p className="text-xs text-danger">{error}</p> : null}
      {entries.length > 0 ? <button type="submit" disabled={busy} className="rounded-md bg-brand py-2.5 text-sm font-medium text-white transition-colors hover:bg-brand-hover disabled:opacity-50">
        {busy ? "上传中 (" + done + "/" + entries.length + ")…" : "上传 PDF" + (entries.length > 1 ? " (" + entries.length + " 个)" : "")}
      </button> : null}
    </form>
  );
}
