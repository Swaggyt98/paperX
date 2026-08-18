"use client";

import { PaperAiToolRail } from "@/components/paper/PaperAiToolRail";
import { PdfDocumentViewer } from "@/components/paper/PdfDocumentViewer";
import { StructuredCardPanel } from "@/components/paper/StructuredCardPanel";
import { TableCitationPopover } from "@/components/citation/TableCitationPopover";
import { FormulaCitationTooltip } from "@/components/citation/FormulaCitationTooltip";
import type { Citation, CitationDetail, Id, PaperDetailResponse, PdfLocation, ParsedFigure, ParsedTable, ParsedFormula } from "@/types";

type PaperReaderLayoutProps = {
  // Legacy props (callers passing full paper detail)
  detail?: PaperDetailResponse | null;
  targetPageNo?: number | null;
  citationLocation?: PdfLocation | null;
  // New kind-aware props (callers passing a Citation directly)
  paperId?: Id;
  page?: number;
  bbox?: [number, number, number, number];
  citation?: Citation | null;
  // Optional preloaded artifacts for popovers
  figure?: ParsedFigure | null;
  table?: ParsedTable | null;
  formula?: ParsedFormula | null;
  // Legacy citationDetail only used for QA path
  legacyCitationDetail?: CitationDetail | null;
};

export function PaperReaderLayout(props: PaperReaderLayoutProps) {
  const { detail, targetPageNo, citationLocation, paperId, page, bbox, citation, figure, table, formula } = props;

  // Kind-aware dispatch (new path)
  if (citation) {
    return (
      <div className="paper-reader-grid" data-testid="pdf-reader-layout">
        <div className="paper-reader-main">
          <PdfDocumentViewer
            paperId={paperId ?? detail?.paper?.id ?? 0}
            filename={detail?.paper?.originalFilename ?? ""}
            targetPageNo={page ?? targetPageNo ?? citation.pageNo ?? null}
            citationLocation={bbox ? {
              pageNo: citation.pageNo,
              pageBox: bbox,
              pageWidth: 0,
              pageHeight: 0,
              sourceRotation: 0,
              lineRects: [bbox],
            } : citationLocation ?? null}
          />
        </div>
        <aside className="min-h-0 overflow-y-auto border-l border-border bg-bg">
          <div className="p-5">
            <div data-testid="citation-popover-wrapper" data-kind={citation.kind}>
              {citation.kind === "TABLE" ? <TableCitationPopover table={table ?? defaultTableFor(citation)} /> : null}
              {citation.kind === "FIGURE" ? (
                <div className="text-sm">
                  <div className="font-medium">{figure?.caption ?? citation.caption ?? "Figure"}</div>
                  <div className="text-xs text-gray-500">p.{citation.pageNo}{citation.targetNo != null ? ` · figure ${citation.targetNo}` : ""}</div>
                </div>
              ) : null}
              {citation.kind === "FORMULA" ? <FormulaCitationTooltip formula={formula ?? defaultFormulaFor(citation)} /> : null}
              {citation.kind === "PARAGRAPH" ? null : null}
            </div>
          </div>
        </aside>
      </div>
    );
  }

  // Legacy path (detail required)
  if (!detail) return null;
  const { paper } = detail;
  return (
    <div className="paper-reader-grid">
      <div className="paper-reader-main">
        <PdfDocumentViewer
          paperId={paper.id}
          filename={paper.originalFilename}
          targetPageNo={targetPageNo}
          citationLocation={citationLocation ?? null}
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

function defaultTableFor(citation: Citation): ParsedTable {
  return {
    tableNo: citation.targetNo ?? 0,
    caption: citation.caption ?? null,
    pageNo: citation.pageNo,
    bbox: citation.bbox,
    rows: [],
  };
}

function defaultFigureFor(citation: Citation): ParsedFigure {
  return {
    figureNo: citation.targetNo ?? 0,
    caption: citation.caption ?? null,
    pageNo: citation.pageNo,
    bbox: citation.bbox,
  };
}

function defaultFormulaFor(citation: Citation): ParsedFormula {
  return {
    formulaNo: citation.targetNo ?? 0,
    pageNo: citation.pageNo,
    bbox: citation.bbox,
    latex: null,
    displayMode: "inline",
  };
}

// Re-export helpers to keep TS strict unused-import checks happy
void defaultFigureFor;
