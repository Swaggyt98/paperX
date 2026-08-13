"use client";

import { useState } from "react";
import Link from "next/link";
import { apiClient, ApiClientError } from "@/lib/api";
import type { CitationDetail, QaCitation } from "@/types";

export function CitationCard({ citation }: { citation: QaCitation }) {
  const [expanded, setExpanded] = useState(false);
  const [detail, setDetail] = useState<CitationDetail | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  async function loadDetail() {
    if (detail || loadingDetail) return;
    setLoadingDetail(true);
    setErrorCode(null);
    try {
      setDetail(await apiClient.getCitation(citation.citationId));
    } catch (error) {
      const code = error instanceof ApiClientError ? error.code : (error as { code?: string })?.code;
      setErrorCode(code ?? "CITE_LOAD_FAILED");
    } finally {
      setLoadingDetail(false);
    }
  }

  return (
    <article className="citation-card">
      <div className="citation-marker" aria-label={`引用 ${citation.label}`}>
        {citation.label}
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
            <Link href={`/papers/${citation.paperId}?page=${citation.pageNo}&paragraphId=${citation.paragraphId}&citationId=${citation.citationId}`}>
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
