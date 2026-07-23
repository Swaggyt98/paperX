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
    return <p className="empty-state">{'还没有知识库。创建第一个研究库后，可以上传 PDF 并跟踪解析状态。'}</p>;
  }

  return (
    <div className="kb-list">
      {items.map((item) => (
        <div className="kb-card" key={item.id}>
          <Link className="kb-card-link" href={`/knowledge-bases/${item.id}`}>
            <h2>{item.name}</h2>
            <p>{item.description}</p>
            <p className="meta">
              {item.researchArea} {'\u00b7'} {item.domain} {'\u00b7'} {item.visibility}
            </p>
            <div className="tag-row">
              {item.tags.map((tag) => (
                <span className="tag" key={tag}>
                  {tag}
                </span>
              ))}
            </div>
          </Link>
          <div className="kb-card-actions">
            {confirming === item.id ? (
              <>
                <button
                  className="button button-danger"
                  type="button"
                  disabled={deleting}
                  onClick={() => {
                    setConfirming(null);
                    onDelete(item.id);
                  }}
                >
                  {'确认删除'}
                </button>
                <button
                  className="button button-secondary"
                  type="button"
                  disabled={deleting}
                  onClick={() => setConfirming(null)}
                >
                  {'取消'}
                </button>
              </>
            ) : (
              <button
                className="button button-danger button-small"
                type="button"
                disabled={deleting}
                onClick={() => setConfirming(item.id)}
              >
                {'删除'}
              </button>
            )}
          </div>
        </div>
      ))}
    </div>
  );
}