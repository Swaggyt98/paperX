import Link from "next/link";
import type { Id, KnowledgeBase } from "@/types";

type KnowledgeBaseSelectorProps = {
  knowledgeBases: KnowledgeBase[];
  selectedId: Id | null;
  onSelect: (id: Id) => void;
};

export function KnowledgeBaseSelector({ knowledgeBases, selectedId, onSelect }: KnowledgeBaseSelectorProps) {
  if (knowledgeBases.length === 0) {
    return (
      <section className="ai-chat-empty panel">
        <h2>还没有可用于问答的知识库</h2>
        <p>先创建知识库并上传论文，再进入 AI 对话区。</p>
        <Link className="button" href="/knowledge-bases">去创建知识库</Link>
      </section>
    );
  }

  return (
    <section className="knowledge-selector panel">
      <label htmlFor="ai-chat-kb">选择知识库</label>
      <select
        id="ai-chat-kb"
        className="input"
        value={selectedId === null ? "" : String(selectedId)}
        onChange={(event) => onSelect(event.target.value)}
      >
        <option value="" disabled>请选择知识库</option>
        {knowledgeBases.map((kb) => (
          <option value={String(kb.id)} key={kb.id}>
            {kb.name}
          </option>
        ))}
      </select>
    </section>
  );
}