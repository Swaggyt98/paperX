"use client";

import { useEffect, useState } from "react";

type RelatedPaper = {
  paperId: number;
  label: string;
  edgeType: string;
  weight: number;
};

type RelatedParagraph = {
  paragraphId: number;
  paperId: number;
  pageNo: number | null;
  quote: string;
  edgeType: string;
};

type GraphNodeDetail = {
  id: number;
  kbId: number;
  nodeType: string;
  label: string;
  paperId: number | null;
  propertiesJson: string | null;
  relatedPapers: RelatedPaper[];
  relatedParagraphs: RelatedParagraph[];
};

export function GraphNodeDetailDialog({
  nodeId,
  kbId,
  onClose,
  onPaperClick,
}: {
  nodeId: number | null;
  kbId: string;
  onClose: () => void;
  onPaperClick: (paperId: number) => void;
}) {
  const [detail, setDetail] = useState<GraphNodeDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (nodeId === null) {
      setDetail(null);
      setError(null);
      return;
    }
    let cancelled = false;
    setDetail(null);
    setError(null);
    fetch(`/api/v1/graphs/nodes/${nodeId}`, { credentials: "include" })
      .then(async (res) => {
        if (!res.ok) throw new Error(`HTTP_${res.status}`);
        return res.json();
      })
      .then((json: GraphNodeDetail) => {
        if (!cancelled) setDetail(json);
      })
      .catch((err: unknown) => {
        if (!cancelled) setError(err instanceof Error ? err.message : "GRAPH_NODE_LOAD_FAILED");
      });
    return () => {
      cancelled = true;
    };
  }, [nodeId]);

  if (nodeId === null) return null;

  return (
    <div
      data-testid="graph-node-detail-dialog"
      role="dialog"
      aria-modal="true"
      style={{
        position: "fixed",
        inset: 0,
        background: "rgba(0,0,0,0.4)",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        zIndex: 100,
      }}
      onClick={onClose}
    >
      <div
        style={{
          background: "#fff",
          padding: 20,
          borderRadius: 8,
          width: 520,
          maxHeight: "80vh",
          overflowY: "auto",
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <h2 style={{ marginTop: 0 }}>节点详情</h2>
        {error && <p className="error-text">加载失败：{error}</p>}
        {!detail && !error && <p>加载中…</p>}
        {detail && (
          <>
            <p>
              <strong>类型：</strong>
              <span className="meta">{detail.nodeType}</span>
            </p>
            <p>
              <strong>标签：</strong>
              {detail.label}
            </p>
            {detail.paperId && (
              <p>
                <strong>论文：</strong>
                <a
                  href="#"
                  onClick={(e) => {
                    e.preventDefault();
                    onPaperClick(detail.paperId!);
                  }}
                >
                  打开论文详情（#{detail.paperId}）
                </a>
              </p>
            )}
            <section>
              <h3>关联论文（{detail.relatedPapers.length}）</h3>
              {detail.relatedPapers.length === 0 ? (
                <p className="meta">暂无关联论文</p>
              ) : (
                <ul>
                  {detail.relatedPapers.map((p) => (
                    <li key={`${p.paperId}-${p.edgeType}`}>
                      <a
                        href="#"
                        onClick={(e) => {
                          e.preventDefault();
                          onPaperClick(p.paperId);
                        }}
                      >
                        {p.label}（{p.edgeType}, weight={p.weight.toFixed(2)}）
                      </a>
                    </li>
                  ))}
                </ul>
              )}
            </section>
            <section>
              <h3>段落引用（{detail.relatedParagraphs.length}）</h3>
              {detail.relatedParagraphs.length === 0 ? (
                <p className="meta">暂无段落引用（MVP 阶段仅返回 evidence 段落；该图谱未关联段落）</p>
              ) : (
                <ul>
                  {detail.relatedParagraphs.map((p) => (
                    <li key={p.paragraphId}>
                      <a
                        href="#"
                        onClick={(e) => {
                          e.preventDefault();
                          onPaperClick(p.paperId);
                        }}
                      >
                        论文 #{p.paperId} 第 {p.pageNo ?? "?"} 页（{p.edgeType}）
                      </a>
                      <div className="meta">{p.quote?.slice(0, 120)}…</div>
                    </li>
                  ))}
                </ul>
              )}
            </section>
            <button type="button" className="button button-secondary" onClick={onClose}>
              关闭
            </button>
          </>
        )}
        <div className="meta">KB {kbId}</div>
      </div>
    </div>
  );
}