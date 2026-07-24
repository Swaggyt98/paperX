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
    <div className="kb-grid">
      {items.map((item) => (
        <div className="kb-card" key={item.id}>
          <Link className="kb-card-body" href={"/knowledge-bases/" + item.id}>
            <h3>{item.name}</h3>
            <p className="meta">{item.researchArea} {String.fromCharCode(183)} {item.domain} {String.fromCharCode(183)} {item.visibility}</p>
            <p className="kb-card-desc">{item.description}</p>
            <div className="tag-row">
              {item.tags.map((tag) => (
                <span className="tag" key={tag}>{tag}</span>
              ))}
            </div>
          </Link>
          <div className="kb-card-foot">
            {confirming === item.id ? (
              <>
                <button className="button button-danger button-small" type="button" disabled={deleting}
                  onClick={() => { setConfirming(null); onDelete(item.id); }}>
                  确认删除
                </button>
                <button className="button button-secondary button-small" type="button" disabled={deleting}
                  onClick={() => setConfirming(null)}>
                  取消
                </button>
              </>
            ) : (
              <button className="button button-secondary button-small" type="button" disabled={deleting}
                onClick={() => setConfirming(item.id)}>
                删除
              </button>
            )}
          </div>
        </div>
      ))}
    </div>
  );
}
