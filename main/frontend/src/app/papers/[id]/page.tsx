"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";
import { PaperTagsEditor } from "@/components/paper/PaperTagsEditor";
import { apiClient } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { CitationDetail, Id, PaperDetailResponse } from "@/types";

type CitationState = { citationId: string; detail: CitationDetail };

function positivePage(value: string | null): number | null {
  if (!value) return null;
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}
function samePaper(left: Id, right: Id): boolean { return String(left) === String(right); }

export default function PaperDetailPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const searchParams = useSearchParams();
  const paperId = params.id as Id;
  const targetPageNo = positivePage(searchParams.get("page"));
  const citationId = searchParams.get("citationId");
  const [detail, setDetail] = useState<PaperDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [citationState, setCitationState] = useState<CitationState | null>(null);

  useEffect(() => {
    if (!hasAccessToken()) { router.replace("/login"); return; }
    let cancelled = false;
    apiClient.getPaperDetail(paperId)
      .then((paperDetail) => { if (cancelled) return; setDetail(paperDetail); setErrorCode(null); })
      .catch(() => { if (!cancelled) setErrorCode("PAPER_DETAIL_LOAD_FAILED"); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [paperId, router]);

  useEffect(() => {
    if (!citationId) { setCitationState(null); return; }
    let cancelled = false;
    apiClient.getCitation(citationId)
      .then((detail) => { if (!cancelled) setCitationState({ citationId, detail }); })
      .catch(() => { if (!cancelled) setCitationState(null); });
    return () => { cancelled = true; };
  }, [citationId]);

  const citationLocation = citationState?.citationId === citationId && samePaper(citationState.detail.paperId, paperId)
    ? citationState.detail.location
    : null;

  if (loading) return <div className="flex flex-1 items-center justify-center bg-[#fafafa]"><p className="text-sm text-text-muted">正在加载论文详情</p></div>;
  if (errorCode) return <div className="flex flex-1 items-center justify-center bg-[#fafafa]"><p className="text-sm text-danger">加载论文详情失败：{errorCode}</p></div>;
  if (!detail) return null;

  const paper = detail.paper;

  return (
    <div className="flex h-[calc(100dvh-3.5rem)] min-h-0 flex-none flex-col bg-[#fafafa]">
      {/* Paper header bar */}
      <div className="flex items-center gap-3.5 border-b border-border bg-bg px-6 py-2.5">
        <div>
          <h1 className="font-serif text-lg font-semibold text-[var(--color-accent-deep)]">{paper.originalFilename}</h1>
          <p className="mt-0.5 text-xs text-text-muted">ID: {paper.id} · {paper.pageCount ?? "?"} 页</p>
        </div>
        <span className={"inline-flex h-[22px] items-center gap-1 rounded-full px-2 text-[11px] font-medium " + (paper.status === "PARSED" ? "bg-[#d1fae5] text-success" : paper.status === "PROCESSING" ? "bg-[#fef3c7] text-warning" : "bg-[#fee2e2] text-danger")}>
          <svg className="h-2.5 w-2.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1"/></svg>
          {paper.status === "PARSED" ? "已解析" : paper.status === "PROCESSING" ? "解析中" : "解析失败"}
        </span>
        <div className="ml-auto flex gap-2">
          <button disabled={!paper.knowledgeBaseId} onClick={() => paper.knowledgeBaseId && router.push(`/ai-chat?kbId=${paper.knowledgeBaseId}`)} className="inline-flex items-center gap-1.5 rounded-sm border border-border-strong bg-bg px-3 py-1.5 text-[13px] transition-colors hover:bg-brand-soft hover:text-brand disabled:opacity-50">
            <svg className="h-3 w-3" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5"><path d="M21 12c0 4.418-4.03 8-9 8a9.86 9.86 0 0 1-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z"/></svg>
            基于此论文提问
          </button>
        </div>
      </div>

      {/* Reader layout */}
      <div className="flex-1 min-h-0">
        <PaperReaderLayout
          detail={detail}
          targetPageNo={targetPageNo}
          citationLocation={citationLocation}
        />
      </div>
    </div>
    <AppShell title="论文详情" eyebrow={`Paper ${paperId}`}>
      {loading ? <p>正在加载论文详情</p> : null}
      {errorCode ? <p className="error-text">加载论文详情失败：{errorCode}</p> : null}
      {detail ? (
        <div className="paper-detail-stack">
          <PaperTagsEditor
            knowledgeBaseId={detail.paper.knowledgeBaseId ?? 0}
            paper={detail.paper}
            onUpdated={(updated) => setDetail({ ...detail, paper: updated })}
          />
          <PaperReaderLayout
            detail={detail}
            targetPageNo={targetPageNo}
            targetParagraphId={targetParagraphId}
            citationBbox={citationBbox}
          />
        </div>
      ) : null}
    </AppShell>
  );
}
