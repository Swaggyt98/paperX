"use client";

import { HighlightedPdfPage } from "@/components/paper/HighlightedPdfPage";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import { PdfPreviewPanel } from "@/components/paper/PdfPreviewPanel";
import { PaperAiToolRail } from "@/components/paper/PaperAiToolRail";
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
        <section className="panel paper-reader-header">
          <div className="toolbar">
            <div>
              <h2>{paper.originalFilename}</h2>
              <p className="meta">
                {paper.pageCount ?? 0} 页 · {(paper.fileSize ? (paper.fileSize / 1048576).toFixed(2) : 0)} MB
              </p>
            </div>
            <PaperStatusBadge status={paper.status} />
          </div>
          {targetPageNo ? (
            <p className="paper-reader-callout">已定位到第 {targetPageNo} 页引用位置</p>
          ) : null}
          {citationBbox ? (
            <p className="paper-reader-callout">
              引用段落 {citationBbox.bbox.join(", ")}（PDF pt 坐标）
            </p>
          ) : null}
        </section>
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
      <PaperAiToolRail knowledgeBaseId={paper.knowledgeBaseId} />
    </div>
  );
}