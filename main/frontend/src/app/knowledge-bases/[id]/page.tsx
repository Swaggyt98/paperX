"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { PaperList } from "@/components/paper/PaperList";
import { PaperUploadPanel } from "@/components/paper/PaperUploadPanel";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import { KnowledgeBaseSummary } from "@/components/knowledge-base/KnowledgeBaseSummary";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, KnowledgeBase, KnowledgeBaseStats, Paper } from "@/types";

type Tab = "papers" | "qa" | "graph" | "stats";
const TABS: { id: Tab; label: string }[] = [
  { id: "papers", label: "论文" },
  { id: "qa", label: "问答" },
  { id: "graph", label: "图谱" },
  { id: "stats", label: "统计" },
];

export default function KnowledgeBaseWorkbenchPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const kbId = params.id as Id;
  const [tab, setTab] = useState<Tab>("papers");
  const [papers, setPapers] = useState<Paper[]>([]);
  const [knowledgeBase, setKnowledgeBase] = useState<KnowledgeBase | null>(null);
  const [activePaperId, setActivePaperId] = useState<Id | null>(null);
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
  const paperLoadRef = useRef<Promise<void> | null>(null);
  const statsRequestId = useRef(0);
  const processingCount = useMemo(() => papers.filter((p) => p.status === "PROCESSING").length, [papers]);
  const parsedCount = useMemo(() => papers.filter((p) => p.status === "PARSED").length, [papers]);
  const failedCount = useMemo(() => papers.filter((p) => p.status === "FAILED").length, [papers]);

  const loadPapers = useCallback(() => {
    if (paperLoadRef.current) return paperLoadRef.current;
    const requestId = ++refreshId.current;
    const request = apiClient.listPapers(kbId)
      .then((response) => {
        if (requestId === refreshId.current) {
          setPapers(response.list);
          setActivePaperId((current) => current ?? response.list[0]?.id ?? null);
          setLoadErrorCode(null);
        }
      })
      .catch((error) => {
        if (requestId === refreshId.current) setLoadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED");
        throw error;
      })
      .finally(() => {
        if (paperLoadRef.current === request) paperLoadRef.current = null;
      });
    paperLoadRef.current = request;
    return request;
  }, [kbId]);

  const loadStats = useCallback(async () => {
    const requestId = ++statsRequestId.current; setStatsLoading(true);
    try { const response = await apiClient.getKnowledgeBaseStats(kbId); if (requestId === statsRequestId.current) { setStats(response); setStatsErrorCode(null); } }
    catch (error) { if (requestId === statsRequestId.current) setStatsErrorCode(error instanceof ApiClientError ? error.code : "KB_STATS_LOAD_FAILED"); }
    finally { if (requestId === statsRequestId.current) setStatsLoading(false); }
  }, [kbId]);

  useEffect(() => {
    if (!hasAccessToken()) { router.replace("/login"); return; }
    loadPapers().catch(() => undefined).finally(() => setLoading(false));
    loadStats();
    apiClient.listKnowledgeBases().then((response) => {
      setKnowledgeBase(response.list.find((item) => String(item.id) === String(kbId)) ?? null);
    }).catch(() => undefined);
  }, [loadPapers, loadStats, router]);

  useEffect(() => {
    if (processingCount === 0) return;
    let cancelled = false; let timer: number;
    const poll = async () => { try { await loadPapers(); } catch {} finally { if (!cancelled) timer = window.setTimeout(poll, 5000); } };
    timer = window.setTimeout(poll, 5000);
    return () => { cancelled = true; if (timer !== undefined) window.clearTimeout(timer); };
  }, [loadPapers, processingCount]);

  useEffect(() => {
    if (!hasAccessToken()) return;
    const timer = window.setTimeout(() => { loadStats(); }, 5000);
    return () => window.clearTimeout(timer);
  }, [loadStats, papers.length, stats?.qaSessionsTotal]);

  async function handleUploadComplete() { try { await loadPapers(); } catch {} await loadStats(); }
  async function handleUpload(file: File, copyrightConfirmed: boolean) {
    setUploadErrorCode(null);
    try { await apiClient.uploadPaper(kbId, file, copyrightConfirmed); } catch (error) { setUploadErrorCode(error instanceof ApiClientError ? error.code : "PAPER_UPLOAD_FAILED"); throw error; }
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

  const activePaper = papers.find((paper) => String(paper.id) === String(activePaperId)) ?? null;

  return (
    <div className="flex flex-1 flex-col min-h-0 bg-[#fafafa]">
      {/* KB Header bar */}
      <div className="flex items-center gap-5 border-b border-border bg-bg px-6 py-[18px]">
        <div>
          <h2 className="font-serif text-[22px] font-semibold text-[var(--color-accent-deep)]">{knowledgeBase?.name ?? "知识库工作台"}</h2>
          <p className="mt-1 text-[13px] text-text-muted">{knowledgeBase ? `${knowledgeBase.researchArea} · ${knowledgeBase.tags.join(" · ")}` : `ID: ${kbId}`}</p>
        </div>
        <div className="flex gap-2">
          <span className="inline-flex h-6 items-center gap-1 rounded-full border border-border bg-bg-subtle px-2.5 text-xs text-text"><b>{papers.length}</b> 论文</span>
          <span className="inline-flex h-6 items-center gap-1 rounded-full border border-border bg-bg-subtle px-2.5 text-xs text-text"><b>{parsedCount}</b> 已解析</span>
          {processingCount > 0 ? <span className="inline-flex h-6 items-center gap-1 rounded-full border border-warning/30 bg-[#fef3c7] px-2.5 text-xs font-medium text-warning">{processingCount} 解析中</span> : null}
        </div>
        <div className="ml-auto flex gap-2">
          <button onClick={() => router.push("/knowledge-bases/" + kbId + "/graph")} className="inline-flex h-9 items-center gap-1.5 rounded-md border border-border-strong bg-bg px-4 text-sm text-text transition-colors hover:bg-bg-subtle">
            <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><circle cx="6" cy="6" r="3"/><circle cx="18" cy="6" r="3"/><circle cx="12" cy="18" r="3"/><line x1="8.5" y1="7.5" x2="15.5" y2="16.5"/><line x1="15.5" y1="7.5" x2="8.5" y2="16.5"/></svg>
            查看关系图
          </button>
          <button onClick={() => router.push("/ai-chat?kbId=" + kbId)} className="inline-flex h-9 items-center gap-1.5 rounded-md bg-brand px-4 text-sm font-medium text-white transition-colors hover:bg-brand-hover">
            用这个知识库提问
            <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M5 12h14M12 5l7 7-7 7"/></svg>
          </button>
        </div>
      </div>

      {/* Errors */}
      {uploadErrorCode ? <p className="bg-danger/5 px-6 py-2 text-sm text-danger">上传失败：{uploadErrorCode}</p> : null}
      {loadErrorCode ? <p className="bg-danger/5 px-6 py-2 text-sm text-danger">加载失败：{loadErrorCode}</p> : null}
      {deleteErrorCode ? <p className="bg-danger/5 px-6 py-2 text-sm text-danger">批量删除失败：{deleteErrorCode}</p> : null}

      {/* Body: left sidebar (240) / center (flex-1) / right detail (320) */}
      <div className="flex flex-1 min-h-0">
        {/* Left sidebar */}
        <aside className="w-60 shrink-0 overflow-y-auto border-r border-border bg-bg">
          <div className="p-3">
            <PaperUploadPanel onUpload={handleUpload} onUploadComplete={handleUploadComplete} />
          </div>
          <div className="px-4 pb-2">
            <p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted">已解析 · {parsedCount}</p>
          </div>
          <div className="px-4 py-1.5 text-[13px] cursor-pointer hover:bg-bg-subtle">
            <span className="flex items-center gap-1.5"><svg className="h-3.5 w-3.5 text-text-muted" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/></svg>全部论文<span className="ml-auto text-[11px] text-text-muted bg-bg-subtle px-1.5 rounded-full">{papers.length}</span></span>
          </div>
          {processingCount > 0 ? (
            <>
              <div className="mt-3 px-4 pb-2"><p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted">解析中 · {processingCount}</p></div>
              <div className="px-4 py-1.5 text-[13px] cursor-pointer hover:bg-bg-subtle">
                <span className="flex items-center gap-1.5"><svg className="h-3.5 w-3.5 text-text-muted" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><polyline points="23 4 23 10 17 10"/><polyline points="1 20 1 14 7 14"/><path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15"/></svg>正在解析<span className="ml-auto text-[11px] text-text-muted bg-bg-subtle px-1.5 rounded-full">{processingCount}</span></span>
              </div>
            </>
          ) : null}
          {failedCount > 0 ? (
            <>
              <div className="mt-3 px-4 pb-2"><p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted">解析失败 · {failedCount}</p></div>
              <div className="px-4 py-1.5 text-[13px] cursor-pointer hover:bg-bg-subtle">
                <span className="flex items-center gap-1.5"><svg className="h-3.5 w-3.5 text-text-muted" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>需重试<span className="ml-auto text-[11px] text-text-muted bg-bg-subtle px-1.5 rounded-full">{failedCount}</span></span>
              </div>
            </>
          ) : null}
        </aside>

        {/* Main area */}
        <main className="flex flex-1 flex-col min-w-0 overflow-y-auto">
          {/* Tabs */}
          <div className="flex h-12 items-center gap-6 border-b border-border bg-bg px-5">
            {TABS.map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => { if (t.id === "graph") { router.push("/knowledge-bases/" + kbId + "/graph"); return; } if (t.id === "qa") { router.push("/ai-chat?kbId=" + kbId); return; } setTab(t.id); }}
                className={"text-sm font-medium pb-3.5 pt-3 border-b-2 transition-colors " + (tab === t.id ? "border-brand text-text" : "border-transparent text-text-muted hover:text-text")}
              >{t.label}</button>
            ))}
            <div className="ml-auto flex gap-2">
              {manageMode ? (
                <>
                  <button disabled={deleting || selected.size === 0} onClick={handleBatchDelete} className="rounded-md bg-danger px-3 py-1 text-xs font-bold text-white hover:bg-red-700 disabled:opacity-50">删除所选（{selected.size}）</button>
                  <button disabled={deleting} onClick={handleToggleManage} className="rounded-md border border-border bg-bg-subtle px-3 py-1 text-xs text-text hover:bg-bg">完成</button>
                </>
              ) : (
                <button disabled={papers.length === 0} onClick={handleToggleManage} className="rounded-md border border-border bg-bg-subtle px-3 py-1 text-xs text-text hover:bg-bg">管理</button>
              )}
              <button className="flex items-center gap-1 rounded-md border border-border bg-bg-subtle px-3 py-1 text-xs text-text hover:bg-bg">
                <svg className="h-3 w-3" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><polygon points="22 3 2 3 10 12.46 10 19 14 21 14 12.46 22 3"/></svg>筛选
              </button>
            </div>
          </div>

          {/* Paper list content */}
          <div className="flex-1 p-5">
            {tab === "stats" ? <KnowledgeBaseSummary stats={stats} loading={statsLoading} errorCode={statsErrorCode} /> : null}
            {tab === "papers" ? (loading ? <p className="text-sm text-text-muted">正在加载论文</p> : (
              <PaperList papers={papers} manageMode={manageMode} selected={selected} onSelectionChange={handleSelectionChange} activePaperId={activePaperId} onPaperSelect={(paper) => setActivePaperId(paper.id)} />
            )) : null}
          </div>
        </main>

        {/* Right detail sidebar */}
        <aside className="w-80 shrink-0 overflow-y-auto border-l border-border bg-bg p-5">
          <h3 className="font-serif text-lg font-semibold text-[var(--color-accent-deep)] mb-1">{activePaper?.originalFilename ?? "论文详情"}</h3>
          <p className="text-xs text-text-muted mb-5">{activePaper ? `论文 #${activePaper.id}` : "选择一篇论文查看详情"}</p>
          <div className="mb-5">
            <p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted mb-2">统计概览</p>
            <div className="rounded-md bg-bg-subtle p-3 text-xs leading-relaxed">
              {activePaper ? <><PaperStatusBadge status={activePaper.status} /> <span className="ml-1">{activePaper.pageCount ?? "—"} 页</span></> : <><span className="inline-flex h-[22px] items-center rounded-full bg-[#d1fae5] px-2 text-[11px] font-medium text-success">已解析</span>&nbsp; {parsedCount} 篇<br/>共 {papers.length} 篇论文 · {processingCount} 篇解析中 · {failedCount} 篇失败</>}
            </div>
          </div>
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted mb-2">快捷操作</p>
            <div className="flex flex-col gap-2">
              {activePaper ? <button onClick={() => router.push("/papers/" + activePaper.id)} className="flex w-full items-center gap-1.5 rounded-md border border-border-strong bg-bg px-3 py-2 text-[13px] text-text transition-colors hover:bg-brand-soft hover:text-brand">在阅读器中打开</button> : null}
              <button onClick={() => router.push("/ai-chat?kbId=" + kbId)} className="flex w-full items-center gap-1.5 rounded-md border border-border-strong bg-bg px-3 py-2 text-[13px] text-text transition-colors hover:bg-brand-soft hover:text-brand">
                <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M21 12c0 4.418-4.03 8-9 8a9.86 9.86 0 0 1-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z"/></svg>
                用此知识库提问
              </button>
              <button onClick={() => router.push("/knowledge-bases/" + kbId + "/graph")} className="flex w-full items-center gap-1.5 rounded-md border border-border-strong bg-bg px-3 py-2 text-[13px] text-text transition-colors hover:bg-brand-soft hover:text-brand">
                <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><circle cx="6" cy="6" r="3"/><circle cx="18" cy="6" r="3"/><circle cx="12" cy="18" r="3"/><line x1="8.5" y1="7.5" x2="15.5" y2="16.5"/><line x1="15.5" y1="7.5" x2="8.5" y2="16.5"/></svg>
                查看关系图
              </button>
            </div>
          </div>
        </aside>
      </div>
    </div>
  );
}
