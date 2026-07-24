"use client";

import { useState } from "react";
import Link from "next/link";
import type { KnowledgeBase } from "@/types";

type KnowledgeBaseListProps = {
  items: KnowledgeBase[];
  deleting: boolean;
  onDelete: (kbId: KnowledgeBase["id"]) => void;
};

export function KnowledgeBaseList({ items, deleting, onDelete }: KnowledgeBaseListProps) {
  const [confirming, setConfirming] = useState<KnowledgeBase["id"] | null>(null);

  if (items.length === 0) {
    return <p className="empty-state">还没有知识库。创建第一个研究库后，可以上传 PDF 并跟踪解析状态。</p>;
  }

  return (
    <div className="kb-list">
      {items.map((item) => (
        <div className="kb-row" key={item.id}>
          <Link className="kb-row-link" href={`/knowledge-bases/${item.id}`}>
            <strong>{item.name}</strong>
            <span className="kb-row-meta">
              {item.researchArea} · {item.domain} · {item.visibility}
            </span>
          </Link>
          <div className="kb-row-actions">
            {confirming === item.id ? (
              <>
                <button
                  className="button button-danger button-small"
                  type="button"
                  disabled={deleting}
                  onClick={() => {
                    setConfirming(null);
                    onDelete(item.id);
                  }}
                >
                  确认删除
                </button>
                <button
                  className="button button-secondary button-small"
                  type="button"
                  disabled={deleting}
                  onClick={() => setConfirming(null)}
                >
                  取消
                </button>
              </>
            ) : (
              <button
                className="button button-danger button-small"
                type="button"
                disabled={deleting}
                onClick={() => setConfirming(item.id)}
              >
                删除
              </button>
            )}
          </div>
        </div>
      ))}
    </div>
  );
}
