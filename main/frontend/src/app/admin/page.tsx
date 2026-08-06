"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { hasAccessToken, hasRole } from "@/lib/auth";
import { AdminUsersPanel } from "@/components/admin/AdminUsersPanel";
import { AdminUsagePanel } from "@/components/admin/AdminUsagePanel";
import { AdminParseFailuresPanel } from "@/components/admin/AdminParseFailuresPanel";
import { AdminBuiltinKbPanel } from "@/components/admin/AdminBuiltinKbPanel";

type AdminTab = "users" | "usage" | "parse-failures" | "builtin-kb";

const TABS: { id: AdminTab; label: string }[] = [
  { id: "users", label: "用户管理" },
  { id: "usage", label: "用量统计" },
  { id: "parse-failures", label: "解析失败" },
  { id: "builtin-kb", label: "内置知识库" },
];

export default function AdminPage() {
  const router = useRouter();
  const [tab, setTab] = useState<AdminTab>("users");
  const [ready, setReady] = useState(false);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }
    if (!hasRole("ROOT")) {
      router.replace("/knowledge-bases");
      return;
    }
    setReady(true);
  }, [router]);

  if (!ready) {
    return null;
  }

  return (
    <AppShell title="后台管理" eyebrow="Admin">
      <nav className="admin-tabs" aria-label="后台管理分组">
        {TABS.map((entry) => (
          <button
            key={entry.id}
            type="button"
            className={"admin-tab" + (tab === entry.id ? " admin-tab-active" : "")}
            onClick={() => setTab(entry.id)}
          >
            {entry.label}
          </button>
        ))}
      </nav>
      <div className="admin-panel">
        {tab === "users" ? <AdminUsersPanel /> : null}
        {tab === "usage" ? <AdminUsagePanel /> : null}
        {tab === "parse-failures" ? <AdminParseFailuresPanel /> : null}
        {tab === "builtin-kb" ? <AdminBuiltinKbPanel /> : null}
      </div>
    </AppShell>
  );
}
