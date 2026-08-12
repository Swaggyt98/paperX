import Link from "next/link";
import type { KnowledgeBase, KnowledgeBaseStats } from "@/types";

export function KbCard({
  knowledgeBase,
  stats,
}: {
  knowledgeBase: KnowledgeBase;
  stats?: KnowledgeBaseStats | null;
}) {
  return (
    <Link
      href={`/knowledge-bases/${knowledgeBase.id}`}
      className="group block rounded-[var(--radius-lg)] focus:outline-none focus-visible:ring-2 focus-visible:ring-brand focus-visible:ring-offset-2"
    >
    <article className="flex min-h-60 flex-col rounded-[var(--radius-lg)] border border-border bg-bg p-6 transition-all group-hover:-translate-y-0.5 group-hover:border-brand group-hover:shadow-md">
      <h2 className="font-serif text-[22px] font-semibold leading-snug text-[var(--color-accent-deep)]">
        {knowledgeBase.name}
      </h2>
      <p className="mt-1.5 text-xs uppercase tracking-[0.02em] text-text-muted">
        {knowledgeBase.researchArea} · {knowledgeBase.domain}
      </p>
      <p className="mt-3.5 line-clamp-2 text-sm leading-relaxed text-text">
        {knowledgeBase.description || "暂未填写研究库简介"}
      </p>
      <div className="mt-4 flex flex-wrap gap-1.5">
        {knowledgeBase.tags.map((tag) => (
          <span key={tag} className="inline-flex h-[22px] items-center rounded-full bg-[var(--color-accent)] px-2.5 text-xs text-[var(--color-accent-deep)]">
            {tag}
          </span>
        ))}
      </div>
      <div className="mt-auto flex items-center justify-between border-t border-border pt-4 text-xs text-text-muted">
        <div className="flex gap-3.5">
          <span><b className="font-semibold text-text">{stats?.papersTotal ?? "—"}</b> 论文</span>
          <span><b className="font-semibold text-text">{stats?.papersParsed ?? "—"}</b> 已解析</span>
        </div>
        <span className="font-medium text-brand">进入 →</span>
      </div>
    </article>
    </Link>
  );
}
