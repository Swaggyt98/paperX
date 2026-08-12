import Link from "next/link";
import type { EvidenceLevel, QaCitation } from "@/types";

const evidenceLabels: Record<EvidenceLevel, string> = {
  HIGH: "SUFFICIENT",
  MEDIUM: "PARTIAL",
  LOW: "LIMITED",
};

export function CitationPanel({
  citations,
  evidenceLevel,
}: {
  citations: QaCitation[];
  evidenceLevel: EvidenceLevel | null;
}) {
  return (
    <aside className="hidden w-80 shrink-0 overflow-y-auto border-l border-border bg-bg p-5 xl:block" aria-label="引用证据">
      <h2 className="font-serif text-lg font-semibold text-[var(--color-accent-deep)]">引用证据</h2>
      <div className="mt-4 space-y-3">
        {citations.length === 0 ? <p className="text-sm text-text-muted">选择一条回答后，这里会汇总引用原文。</p> : null}
        {citations.map((citation) => (
          <article key={String(citation.citationId)} className="rounded-md border border-border bg-bg p-3.5">
            <div className="flex items-start justify-between gap-3">
              <h3 className="text-[13px] font-semibold leading-snug text-text">{citation.paperTitle}</h3>
              <span className="shrink-0 text-xs text-text-muted">p.{citation.pageNo}</span>
            </div>
            <p className="mt-2 line-clamp-4 text-xs leading-relaxed text-text-muted">“{citation.quoteText}”</p>
            <div className="mt-2 flex items-center justify-between border-t border-border pt-2 text-[11px] text-text-muted">
              <span>段落 #{citation.paragraphId}</span>
              <Link className="font-medium text-brand" href={`/papers/${citation.paperId}?page=${citation.pageNo}&paragraphId=${citation.paragraphId}&citationId=${citation.citationId}`}>
                跳转到 PDF
              </Link>
            </div>
          </article>
        ))}
      </div>
      {evidenceLevel ? (
        <div className="mt-6">
          <div className="flex items-center justify-between text-[11px]">
            <span className="text-text-muted">证据充分度</span>
            <b className="text-success">{evidenceLabels[evidenceLevel]}</b>
          </div>
          <div className="mt-2 h-1 overflow-hidden rounded-full bg-bg-subtle">
            <div className="h-full bg-gradient-to-r from-success to-brand" style={{ width: evidenceLevel === "HIGH" ? "90%" : evidenceLevel === "MEDIUM" ? "65%" : "35%" }} />
          </div>
        </div>
      ) : null}
    </aside>
  );
}
