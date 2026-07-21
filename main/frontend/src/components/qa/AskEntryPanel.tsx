import Link from "next/link";
import type { Id } from "@/types";

export function AskEntryPanel({ kbId }: { kbId: Id }) {
  return (
    <section className="panel">
      <h2>询问这个知识库</h2>
      <p>基于当前论文证据提问，查看证据强度并追溯到原始段落。</p>
      <Link className="button button-secondary" href={`/knowledge-bases/${kbId}/qa`}>
        进入问答工作区
      </Link>
    </section>
  );
}
