"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperList } from "@/components/paper/PaperList";
import { PaperUploadPanel } from "@/components/paper/PaperUploadPanel";
import { AskEntryPanel } from "@/components/qa/AskEntryPanel";
import { KnowledgeBaseSummary } from "@/components/knowledge-base/KnowledgeBaseSummary";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, KnowledgeBaseStats, Paper } from "@/types";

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
  const [stats, setStats] = useState<KnowledgeBaseStats | null>(null);
  const [statsLoading, setStatsLoading] = useState(true);
  const [statsErrorCode, setStatsErrorCode] = useState<string | null>(null);
  const refreshId = useRef(0);
  const statsRequestId = useRef(0);
  const processingCount = useMemo(() => papers.filter((p) => p.status === "PROCESSING").length, [papers]);

  const loadPapers = useCallback(async () => {
    const requestId = ++refreshId.current;
    try {
      const response = await apiClient.listPapers(kbId);
      if (requestId === refreshId.current) { setPapers(response.list); setLoadErrorCode(null); }
    } catch (error) {
      if (requestId === refreshId.current) setLoadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED");
      throw error;
    }
  }, [kbId]);

  const loadStats = useCallback(async () => {
    const requestId = ++statsRequestId.current;
    setStatsLoading(true);
    try {
      const response = await apiClient.getKnowledgeBaseStats(kbId);
      if (requestId === statsRequestId.current) {
        setStats(response);
        setStatsErrorCode(null);
      }
    } catch (error) {
      if (requestId === statsRequestId.current) {
        setStatsErrorCode(error instanceof ApiClientError ? error.code : "KB_STATS_LOAD_FAILED");
      }
    } finally {
      if (requestId === statsRequestId.current) {
        setStatsLoading(false);
      }
    }
  }, [kbId]);

  useEffect(() => {
    if (!hasAccessToken()) { router.replace("/login"); return; }
    loadPapers().catch(() => undefined).finally(() => setLoading(false));
    loadStats();
  }, [loadPapers, loadStats, router]);

  useEffect(() => {
    if (processingCount === 0) return;
    let cancelled = false; let timer;
    const poll = async () => { try { await loadPapers(); } catch {} finally { if (!cancelled) timer = window.setTimeout(poll, 5000); } };
    timer = window.setTimeout(poll, 5000);
    return () => { cancelled = true; if (timer !== undefined) window.clearTimeout(timer); };
  }, [loadPapers, processingCount]);

  useEffect(() => {
    if (!hasAccessToken()) return;
    const timer = window.setTimeout(() => { loadStats(); }, 5000);
    return () => window.clearTimeout(timer);
  }, [loadStats, papers.length, stats?.qaSessionsTotal]);

  async function handleUploadComplete() {
    try { await loadPapers(); } catch {}
    await loadStats();
  }

  async function handleUpload(file: File, copyrightConfirmed: boolean) {
    setUploadErrorCode(null);
    try { await apiClient.uploadPaper(kbId, file, copyrightConfirmed); }
    catch (error) { setUploadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_UPLOAD_FAILED"); throw error; }
    try { await loadPapers(); } catch {}
    await loadStats();
  }

  function handleSelectionChange(paperId: Id, checked: boolean) {
    setSelected((prev) => { const next = new Set(prev); if (checked) next.add(paperId); else next.delete(paperId); return next; });
  }

  function handleToggleManage() { setManageMode((prev) => { if (prev) { setSelected(new Set()); setDeleteErrorCode(null); } return !prev; }); }

  async function handleBatchDelete() {
    if (selected.size === 0) return;
    setDeleting(true); setDeleteErrorCode(null);
    try { await apiClient.batchDeletePapers(Array.from(selected)); setSelected(new Set()); setManageMode(false); await loadPapers(); await loadStats(); }
    catch (error) { setDeleteErrorCode(error instanceof ApiClientError ? error.code : "PAPER_BATCH_DELETE_FAILED"); }
    finally { setDeleting(false); }
  }

  return (
    <AppShell title="知识库工作台" eyebrow={"Knowledge base " + kbId}>
      {uploadErrorCode ? <p className="error-text">上传失败：{uploadErrorCode}</p> : null}
      {loadErrorCode ? <p className="error-text">加载失败：{loadErrorCode}</p> : null}
      {deleteErrorCode ? <p className="error-text">批量删除失败：{deleteErrorCode}</p> : null}
      <section className="kb-stats-line">
        <span className="meta">共 {papers.length} 篇论文</span>
        {processingCount > 0 && <span className="status-badge status-processing">{processingCount} 篇解析中</span>}
        <KnowledgeBaseSummary stats={stats} loading={statsLoading} errorCode={statsErrorCode} />
      </section>
      <section className="toolbar">
        <AskEntryPanel kbId={kbId} />
        <button className="button button-secondary" type="button" onClick={() => router.push("/knowledge-bases/" + kbId + "/graph")}>查看关系图</button>
        {manageMode ? (
          <div className="manage-actions">
            <button className="button button-danger" type="button" disabled={deleting || selected.size === 0} onClick={handleBatchDelete}>
              {deleting ? "正在删除…" : "删除所选（" + selected.size + "）"}
            </button>
            <button className="button button-secondary" type="button" disabled={deleting} onClick={handleToggleManage}>完成</button>
          </div>
        ) : (
          <button className="button button-secondary" type="button" disabled={papers.length === 0} onClick={handleToggleManage}>管理</button>
        )}
      </section>
      <section>
          <PaperUploadPanel onUpload={handleUpload} onUploadComplete={handleUploadComplete} />
          {loading ? <p>正在加载论文</p> : (
            <PaperList papers={papers} manageMode={manageMode} selected={selected} onSelectionChange={handleSelectionChange} />
          )}
        </section>
    </AppShell>
  );
}
