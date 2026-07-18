import { AppShell } from "@/components/app/AppShell";

export default function AdminPage() {
  return (
    <AppShell title="后台管理" eyebrow="Admin">
      <section className="panel">
        <h2>后台管理未接入</h2>
        <p>用户、白名单、用量、失败日志和内置库维护会在 Admin API 完成后接入。</p>
      </section>
    </AppShell>
  );
}

