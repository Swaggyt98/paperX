"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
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
    if (!hasAccessToken()) { router.replace("/login"); return; }
    if (!hasRole("ROOT")) { router.replace("/knowledge-bases"); return; }
    setReady(true);
  }, [router]);

  if (!ready) return null;

  return (
    <div className="flex flex-1 flex-col bg-[var(--color-bg-dark)] text-[var(--color-text-on-dark)]">
      {/* Tab bar */}
      <div className="flex items-center gap-1 border-b border-[#262626] px-6 py-3" aria-label="后台管理分组">
        {TABS.map((entry) => (
          <button
            key={entry.id} type="button"
            onClick={() => setTab(entry.id)}
            className={"rounded px-4 py-1.5 text-sm font-medium transition-colors " +
              (tab === entry.id ? "bg-brand text-white" : "text-[#94a3b8] hover:bg-[#1a1a1a] hover:text-[#e5e7eb]")}
          >{entry.label}</button>
        ))}
      </div>

      {/* Content */}
      <div className="flex-1 px-6 py-4">
        {tab === "users" ? <AdminUsersPanel /> : null}
        {tab === "usage" ? <AdminUsagePanel /> : null}
        {tab === "parse-failures" ? <AdminParseFailuresPanel /> : null}
        {tab === "builtin-kb" ? <AdminBuiltinKbPanel /> : null}
      </div>
    </div>
  );
}