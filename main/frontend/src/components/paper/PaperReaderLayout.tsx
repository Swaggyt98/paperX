"use client";

import { HighlightedPdfPage } from "@/components/paper/HighlightedPdfPage";
import { PdfPreviewPanel } from "@/components/paper/PdfPreviewPanel";
import { PaperAiToolRail } from "@/components/paper/PaperAiToolRail";
import { StructuredCardPanel } from "@/components/paper/StructuredCardPanel";
import type { PaperDetailResponse } from "@/types";

type PaperReaderLayoutProps = {
  detail: PaperDetailResponse;
  targetPageNo?: number | null;
  targetParagraphId?: string | null;
  citationBbox?: { pageNo: number; bbox: number[] } | null;
};

export function PaperReaderLayout({ detail, targetPageNo, targetParagraphId, citationBbox }: PaperReaderLayoutProps) {
  const { paper } = detail;
  const shouldOverlayHighlight =
    citationBbox !== null && citationBbox !== undefined && targetPageNo === citationBbox.pageNo;
  return (
    <div className="paper-reader-grid">
      <div className="paper-reader-main">
        <div className="flex h-12 shrink-0 items-center gap-8 border-b border-slate-600 bg-slate-700 px-6 text-xs text-slate-100">
          <span>第 {targetPageNo ?? 1} 页 / {paper.pageCount ?? "—"}</span>
          <span>{(paper.fileSize ? (paper.fileSize / 1048576).toFixed(2) : 0)} MB</span>
          {citationBbox ? <span className="text-amber-300">已定位引用高亮</span> : null}
        </div>
        {shouldOverlayHighlight && targetPageNo !== null && targetPageNo !== undefined ? (
          <HighlightedPdfPage
            paperId={paper.id}
            pageNumber={targetPageNo}
            bboxes={[citationBbox]}
          />
        ) : (
          <PdfPreviewPanel paperId={paper.id} filename={paper.originalFilename} targetPageNo={targetPageNo} />
        )}
      </div>
      <aside className="min-h-0 overflow-y-auto border-l border-border bg-bg">
        <PaperAiToolRail knowledgeBaseId={paper.knowledgeBaseId} />
        <div className="border-t border-border px-5 py-5">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="font-serif text-base font-semibold text-[var(--color-accent-deep)]">结构化卡片</h2>
            {detail.card?.status === "SUCCEEDED" ? <span className="rounded-full bg-brand-soft px-2 py-0.5 text-[10px] text-brand">AI 已抽取</span> : null}
          </div>
          <StructuredCardPanel card={detail.card ?? null} />
        </div>
      </aside>
    </div>
  );
}
