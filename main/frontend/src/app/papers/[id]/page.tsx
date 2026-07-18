import { AppShell } from "@/components/app/AppShell";

export default function PaperDetailPage() {
  return (
    <AppShell title="论文详情" eyebrow="Paper detail">
      <section className="panel">
        <h2>论文详情未接入</h2>
        <p>PDF 查看器、阅读卡片和引用高亮会在论文详情 API 与解析产物 API 准备好后接入。</p>
      </section>
    </AppShell>
  );
}
