import Link from "next/link";
import type { Id } from "@/types";

export function AskEntryPanel({ kbId }: { kbId: Id }) {
  return (
    <section className="panel ask-entry-panel">
      <span className="eyebrow">AI CHAT</span>
      <h2>询问这个知识库</h2>
      <p>基于当前论文证据提问，查看证据强度并追溯到原始引用。</p>
      <Link className="button" href={`/ai-chat?kbId=${kbId}`}>
        用这个知识库提问
      </Link>
    </section>
  );
}