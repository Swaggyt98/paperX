"use client";

import { useState } from "react";
import Link from "next/link";
import { FileText, Image as ImageIcon, Sigma, Table as TableIcon } from "lucide-react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { CitationDetail, CitationKind, Id } from "@/types";

type CitationCardCitation = {
  // Legacy QaCitation fields
  citationId?: Id;
  label?: string;
  paperId?: Id;
  paperTitle?: string;
  paragraphId?: Id;
  pageNo?: number;
  quoteText?: string;
  supportClaim?: string;
  // New Citation (kind-aware) fields
  id?: Id;
  kind?: CitationKind;
  targetNo?: number | null;
  caption?: string | null;
  bbox?: [number, number, number, number];
};

const KIND_ICONS: Record<CitationKind, JSX.Element> = {
  PARAGRAPH: <FileText aria-label="段落引用" data-testid="citation-kind-icon-PARAGRAPH" />,
  TABLE: <TableIcon aria-label="表格引用" data-testid="citation-kind-icon-TABLE" />,
  FIGURE: <ImageIcon aria-label="图片引用" data-testid="citation-kind-icon-FIGURE" />,
  FORMULA: <Sigma aria-label="公式引用" data-testid="citation-kind-icon-FORMULA" />,
};

export function CitationCard({ citation }: { citation: CitationCardCitation }) {
  const [expanded, setExpanded] = useState(false);
  const [detail, setDetail] = useState<CitationDetail | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  const citeId = citation.citationId ?? citation.id ?? null;
  const kindIcon = citation.kind ? KIND_ICONS[citation.kind] : null;

  async function loadDetail() {
    if (detail || loadingDetail || citeId == null) return;
    setLoadingDetail(true);
    setErrorCode(null);
    try {
      setDetail(await apiClient.getCitation(citeId));
    } catch (error) {
      const code = error instanceof ApiClientError ? error.code : (error as { code?: string })?.code;
      setErrorCode(code ?? "CITE_LOAD_FAILED");
    } finally {
      setLoadingDetail(false);
    }
  }

  // Kind-aware citation: render left icon + caption + pageNo/targetNo meta
  if (citation.kind) {
    return (
      <article className="citation-card citation-card-kind">
        <div className="citation-marker citation-kind-icon" aria-label={citation.kind === "FORMULA" ? "公式引用" : citation.kind === "TABLE" ? "表格引用" : citation.kind === "FIGURE" ? "图片引用" : "段落引用"}>
          {kindIcon}
        </div>
        <div className="citation-content">
          {citation.caption ? <div className="citation-caption text-sm font-medium">{citation.caption}</div> : null}
          <div className="citation-heading">
            <strong>{citation.paperTitle ?? (citation.paperId ? `Paper ${citation.paperId}` : "")}</strong>
            <span>第 {citation.pageNo ?? "?"} 页</span>
          </div>
          <div className="citation-meta text-xs text-gray-500">
            p.{citation.pageNo ?? "?"}
            {citation.targetNo != null ? ` · ${citation.kind.toLowerCase()} ${citation.targetNo}` : ""}
          </div>
          {citation.quoteText ? <p className="citation-claim">支持：{citation.supportClaim ?? citation.quoteText}</p> : null}
          {citation.quoteText ? (
            <>
              <button className="text-button" type="button" aria-expanded={expanded} onClick={() => setExpanded((value) => !value)}>
                {expanded ? "收起原文" : "展开原文"}
              </button>
              {expanded ? (
                <blockquote className="citation-quote">
                  {citation.quoteText}
                  {citeId != null && citation.paperId != null ? (
                    <Link href={`/papers/${citation.paperId}?page=${citation.pageNo ?? 1}&paragraphId=${citation.paragraphId ?? ""}&citationId=${citeId}`}>
                      查看论文位置
                    </Link>
                  ) : null}
                </blockquote>
              ) : null}
            </>
          ) : null}
          {citeId != null ? (
            <>
              <button className="text-button citation-detail-button" type="button" disabled={loadingDetail} onClick={loadDetail}>
                {loadingDetail ? "正在加载定位…" : "加载完整定位"}
              </button>
              {detail ? <p className="meta">{detail.location ? "已获取原文定位" : "该引用暂无精确位置"}</p> : null}
              {errorCode ? <p className="error-text" role="alert">{errorCode}</p> : null}
            </>
          ) : null}
        </div>
      </article>
    );
  }

  // Legacy path (no kind): keep existing QaCitation UI
  const legacyCitationId = citation.citationId as Id;
  return (
    <article className="citation-card">
      <div className="citation-marker" aria-label={`引用 ${citation.label ?? legacyCitationId}`}>
        {citation.label ?? legacyCitationId}
      </div>
      <div className="citation-content">
        <div className="citation-heading">
          <strong>{citation.paperTitle}</strong>
          <span>第 {citation.pageNo} 页</span>
        </div>
        <p className="citation-claim">支持：{citation.supportClaim}</p>
        <button className="text-button" type="button" aria-expanded={expanded} onClick={() => setExpanded((value) => !value)}>
          {expanded ? "收起原文" : "展开原文"}
        </button>
        {expanded ? (
          <blockquote className="citation-quote">
            {citation.quoteText}
            <Link href={`/papers/${citation.paperId}?page=${citation.pageNo}&paragraphId=${citation.paragraphId}&citationId=${legacyCitationId}`}>
              查看论文位置
            </Link>
          </blockquote>
        ) : null}
        <button className="text-button citation-detail-button" type="button" disabled={loadingDetail} onClick={loadDetail}>
          {loadingDetail ? "正在加载定位…" : "加载完整定位"}
        </button>
        {detail ? <p className="meta">{detail.location ? "已获取原文定位" : "该引用暂无精确位置"}</p> : null}
        {errorCode ? <p className="error-text" role="alert">{errorCode}</p> : null}
      </div>
    </article>
  );
}
