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
    if (!files || files.length === 0) {
      setEntries([]);
      return;
    }
    const fileArray = Array.from(files);
    const validationError = validateMultiFiles(fileArray);
    if (validationError) {
      setError(validationError);
      setEntries([]);
      return;
    }
    setEntries(fileArray.map((file) => ({ file, status: "pending" })));
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    if (entries.length === 0) {
      setError("\u8bf7\u9009\u62e9 PDF \u6587\u4ef6");
      return;
    }
    if (!copyrightConfirmed) {
      setError("\u8bf7\u5148\u786e\u8ba4\u7248\u6743\u58f0\u660e");
      return;
    }

    console.log("[Panel] Starting upload, entries:", entries.length);
    setBusy(true);
    const updated = [...entries];
    let hasFailure = false;

    for (let i = 0; i < updated.length; i++) {
      if (updated[i].status === "done") continue;
      updated[i] = { ...updated[i], status: "uploading" };
      setEntries([...updated]);
      try {
        console.log("[Panel] Uploading file", i+1, "of", updated.length, ":", updated[i].file.name, "size:", updated[i].file.size);
        await onUpload(updated[i].file, copyrightConfirmed);
        console.log("[Panel] File", i+1, "done");
        updated[i] = { ...updated[i], status: "done" };
      } catch {
        updated[i] = { ...updated[i], status: "failed", error: "\u4e0a\u4f20\u5931\u8d25" };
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

  const pending = entries.filter((e) => e.status === "pending").length;
  const uploading = entries.filter((e) => e.status === "uploading").length;
  const done = entries.filter((e) => e.status === "done").length;
  const failed = entries.filter((e) => e.status === "failed").length;

  return (
    <form className="panel upload-panel form-grid" onSubmit={handleSubmit}>
      <h2>{'\u4e0a\u4f20 PDF'}</h2>
      <label>
        {'\u9009\u62e9 PDF\uff08\u652f\u6301\u591a\u9009\uff09'}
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
        <ul className="upload-file-list">
          {entries.map((entry, index) => (
            <li key={index} className={`upload-file-item upload-file-${entry.status}`}>
              <span className="upload-file-name">{entry.file.name}</span>
              <span className="upload-file-size">{'\uff08'}{(entry.file.size / (1024 * 1024)).toFixed(2)} MB{'\uff09'}</span>
              {entry.status === "pending" ? (
                <span className="upload-file-tag">{'\u7b49\u5f85\u4e0a\u4f20'}</span>
              ) : entry.status === "uploading" ? (
                <span className="upload-file-tag">{'\u4e0a\u4f20\u4e2d\u2026'}</span>
              ) : entry.status === "done" ? (
                <span className="upload-file-tag upload-file-ok">{'\u2713'}</span>
              ) : (
                <span className="upload-file-tag upload-file-err">{entry.error}</span>
              )}
              {!busy ? (
                <button type="button" className="upload-file-remove" onClick={() => removeEntry(index)} aria-label="\u79fb\u9664">
                  {'\u00d7'}
                </button>
              ) : null}
            </li>
          ))}
        </ul>
      ) : null}

      {pending + done > 0 || uploading > 0 ? (
        <p className="meta">
          {'\u5171'} {entries.length} {'\u4e2a\u6587\u4ef6'} {'\u00b7'} {'\u5df2\u5b8c\u6210'} {done} {'\u00b7'} {'\u5931\u8d25'} {failed}
        </p>
      ) : null}

      <label>
        <input
          type="checkbox"
          checked={copyrightConfirmed}
          disabled={busy}
          onChange={(event) => setCopyrightConfirmed(event.target.checked)}
        />
        {'\u6211\u786e\u8ba4\u6709\u6743\u4e0a\u4f20\u5e76\u89e3\u6790\u8fd9\u4e9b PDF'}
      </label>
      {error ? <p className="error-text">{error}</p> : null}
      <button className="button" type="submit" disabled={busy || entries.length === 0}>
        {busy ? `\u4e0a\u4f20\u4e2d (${done}/${entries.length})\u2026` : `\u4e0a\u4f20 PDF${entries.length > 1 ? ` (${entries.length} \u4e2a)` : ""}`}
      </button>
    </form>
  );
}