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
      <section className="ai-chat-empty">
        <h2>还没有可用于问答的知识库</h2>
        <p>先创建知识库并上传论文，再进入 AI 对话区。</p>
        <Link className="button" href="/knowledge-bases">去创建知识库</Link>
      </section>
    );
  }

  return (
    <section className="w-full">
      <label className="sr-only" htmlFor="ai-chat-kb">当前知识库</label>
      <select
        id="ai-chat-kb"
        className="h-9 w-full rounded-md border border-brand bg-brand-soft px-3 text-[13px] font-medium text-brand outline-none focus:ring-2 focus:ring-brand/20"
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
