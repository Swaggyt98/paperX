"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperList } from "@/components/paper/PaperList";
import { PaperUploadPanel } from "@/components/paper/PaperUploadPanel";
import { AskEntryPanel } from "@/components/qa/AskEntryPanel";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, Paper } from "@/types";

export default function KnowledgeBaseWorkbenchPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const kbId = params.id as Id;
  const [papers, setPapers] = useState<Paper[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadErrorCode, setLoadErrorCode] = useState<string | null>(null);
  const [uploadErrorCode, setUploadErrorCode] = useState<string | null>(null);
  const [manageMode, setManageMode] = useState(false);
  const [selected, setSelected] = useState<Set<Id>>(new Set());
  const [deleting, setDeleting] = useState(false);
  const [deleteErrorCode, setDeleteErrorCode] = useState<string | null>(null);
  const refreshId = useRef(0);

  const processingCount = useMemo(() => papers.filter((paper) => paper.status === "PROCESSING").length, [papers]);
const parsedCount = useMemo(() => papers.filter((paper) => paper.status === "PARSED").length, [papers]);


  const loadPapers = useCallback(async () => {
    const requestId = ++refreshId.current;

    try {
      const response = await apiClient.listPapers(kbId);
      if (requestId === refreshId.current) {
        setPapers(response.list);
        setLoadErrorCode(null);
      }
    } catch (error) {
      if (requestId === refreshId.current) {
        setLoadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED");
      }
      throw error;
    }
  }, [kbId]);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadPapers()
      .catch(() => undefined)
      .finally(() => setLoading(false));
  }, [loadPapers, router]);

  useEffect(() => {
    if (processingCount === 0) {
      return;
    }

    let cancelled = false;
    let timer: number | undefined;

    const poll = async () => {
      try {
        await loadPapers();
      } catch {
        // The refresh function records the stable error code for the active request.
      } finally {
        if (!cancelled) {
          timer = window.setTimeout(poll, 5000);
        }
      }
    };

    timer = window.setTimeout(poll, 5000);

    return () => {
      cancelled = true;
      if (timer !== undefined) {
        window.clearTimeout(timer);
      }
    };
  }, [loadPapers, processingCount]);


  async function handleUploadComplete() {
    try {
      await loadPapers();
    } catch {
      // Upload already succeeded; keep stale paper list if refresh fails.
    }
  }
  async function handleUpload(file: File, copyrightConfirmed: boolean) {
    console.log("[Page] handleUpload called, file:", file.name, "size:", file.size, "kbId:", kbId);
    setUploadErrorCode(null);
    try {
      console.log("[Page] Calling apiClient.uploadPaper, kbId:", kbId, "file:", file.name, "confirmed:", copyrightConfirmed);
      const result = await apiClient.uploadPaper(kbId, file, copyrightConfirmed);
      console.log("[Page] uploadPaper returned:", JSON.stringify(result));
    } catch (error) {
      console.error("[Page] uploadPaper threw:", error);
      setUploadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_UPLOAD_FAILED");
      throw error;
    }

    try {
      await loadPapers();
    } catch {
      // The upload already succeeded, so the panel should reset instead of offering a retry.
    }
  }

  function handleSelectionChange(paperId: Id, checked: boolean) {
    setSelected((prev) => {
      const next = new Set(prev);
      if (checked) {
        next.add(paperId);
      } else {
        next.delete(paperId);
      }
      return next;
    });
  }

  function handleToggleManage() {
    setManageMode((prev) => {
      if (prev) {
        // Exiting manage mode: clear selection
        setSelected(new Set());
        setDeleteErrorCode(null);
      }
      return !prev;
    });
  }

  async function handleBatchDelete() {
    if (selected.size === 0) return;
    setDeleting(true);
    setDeleteErrorCode(null);
    try {
      await apiClient.batchDeletePapers(Array.from(selected));
      setSelected(new Set());
      setManageMode(false);
      await loadPapers();
    } catch (error) {
      setDeleteErrorCode(error instanceof ApiClientError ? error.code : "PAPER_BATCH_DELETE_FAILED");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <AppShell title={'\u77e5\u8bc6\u5e93\u5de5\u4f5c\u53f0'} eyebrow={`Knowledge base ${kbId}`}>
      <section className="toolbar">
        <p className="meta">
          {'\u5171'} {papers.length} {'\u7bc7\u8bba\u6587'} {'\u00b7'} {processingCount} {'\u7bc7\u89e3\u6790\u4e2d'}
        </p>
        {manageMode ? (
          <div className="manage-actions">
            <button
              className="button button-danger"
              type="button"
              disabled={deleting || selected.size === 0}
              onClick={handleBatchDelete}
            >
              {deleting ? '\u6b63\u5728\u5220\u9664\u2026' : `\u5220\u9664\u6240\u9009 (${selected.size})`}
            </button>
            <button
              className="button button-secondary"
              type="button"
              disabled={deleting}
              onClick={handleToggleManage}
            >
              {'\u5b8c\u6210'}
            </button>
          </div>
        ) : (
          <button
            className="button button-secondary"
            type="button"
            disabled={papers.length === 0}
            onClick={handleToggleManage}
          >
            {'\u7ba1\u7406'}
          </button>
        )}
      </section>
      {uploadErrorCode ? <p className="error-text">{'\u4e0a\u4f20\u5931\u8d25\uff1a'}{uploadErrorCode}</p> : null}
      {loadErrorCode ? <p className="error-text">{'\u52a0\u8f7d\u6216\u5237\u65b0\u5931\u8d25\uff1a'}{loadErrorCode}</p> : null}
      {deleteErrorCode ? <p className="error-text">{'\u6279\u91cf\u5220\u9664\u5931\u8d25\uff1a'}{deleteErrorCode}</p> : null}
      <section className="kb-stats-grid" aria-label="知识库统计">
        <div className="kb-stat">
          <span>论文总数</span>
          <strong>{papers.length}</strong>
        </div>
        <div className="kb-stat">
          <span>解析中</span>
          <strong>{processingCount}</strong>
        </div>
        <div className="kb-stat">
          <span>可用于问答</span>
          <strong>{parsedCount}</strong>
        </div>
      </section>
      <div className="grid-two">
        <section>
          <PaperUploadPanel onUpload={handleUpload} onUploadComplete={handleUploadComplete} />
          {loading ? <p>{'\u6b63\u5728\u52a0\u8f7d\u8bba\u6587'}</p> : (
            <PaperList
              papers={papers}
              manageMode={manageMode}
              selected={selected}
              onSelectionChange={handleSelectionChange}
            />
          )}
        </section>
        <AskEntryPanel kbId={kbId} />
      </div>
    </AppShell>
  );
}