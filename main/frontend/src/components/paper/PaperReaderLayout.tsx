"use client";

import { PaperAiToolRail } from "@/components/paper/PaperAiToolRail";
import { PdfDocumentViewer } from "@/components/paper/PdfDocumentViewer";
import { StructuredCardPanel } from "@/components/paper/StructuredCardPanel";
import type { PaperDetailResponse, PdfLocation } from "@/types";

type PaperReaderLayoutProps = {
  detail: PaperDetailResponse;
  targetPageNo?: number | null;
  citationLocation?: PdfLocation | null;
};

export function PaperReaderLayout({ detail, targetPageNo, citationLocation }: PaperReaderLayoutProps) {
  const { paper } = detail;
  return (
    <div className="paper-reader-grid">
      <div className="paper-reader-main">
        <PdfDocumentViewer
          paperId={paper.id}
          filename={paper.originalFilename}
          targetPageNo={targetPageNo}
          citationLocation={citationLocation}
        />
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
