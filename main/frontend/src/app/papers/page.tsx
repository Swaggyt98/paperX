import { AppShell } from "@/components/app/AppShell";

export default function PapersPage() {
  return (
    <AppShell title="论文" eyebrow="Papers">
      <section className="panel">
        <h2>论文入口</h2>
        <p>第一版请从具体知识库进入论文列表。全局论文检索：在论文详情和筛选 API 完成后接入。</p>
      </section>
    </AppShell>
  );
}

