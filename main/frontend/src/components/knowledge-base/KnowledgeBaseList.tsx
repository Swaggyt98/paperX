import Link from "next/link";
import type { KnowledgeBase } from "@/types";

export function KnowledgeBaseList({ items }: { items: KnowledgeBase[] }) {
  if (items.length === 0) {
    return <p className="empty-state">还没有知识库。创建第一个研究库后，可以上传 PDF 并跟踪解析状态。</p>;
  }

  return (
    <div className="kb-list">
      {items.map((item) => (
        <Link className="kb-card" href={`/knowledge-bases/${item.id}`} key={item.id}>
          <h2>{item.name}</h2>
          <p>{item.description}</p>
          <p className="meta">
            {item.researchArea} · {item.domain} · {item.visibility}
          </p>
          <div className="tag-row">
            {item.tags.map((tag) => (
              <span className="tag" key={tag}>
                {tag}
              </span>
            ))}
          </div>
        </Link>
      ))}
    </div>
  );
}
