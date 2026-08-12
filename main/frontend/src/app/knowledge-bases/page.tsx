"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { KnowledgeBaseCreateDialog } from "@/components/knowledge-base/KnowledgeBaseCreateDialog";
import { KbCard } from "@/components/knowledge-base/KbCard";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { CreateKnowledgeBaseRequest, KnowledgeBase, KnowledgeBaseStats } from "@/types";

export default function KnowledgeBasesPage() {
  const router = useRouter();
  const [items, setItems] = useState<KnowledgeBase[]>([]);
  const [statsById, setStatsById] = useState<Record<string, KnowledgeBaseStats>>({});
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function loadKnowledgeBases(errorMessage = "加载失败") {
    setErrorCode(null); setErrorMessage(null);
    try {
      const response = await apiClient.listKnowledgeBases();
      setItems(response.list);
      const stats = await Promise.all(response.list.map(async (item) => {
        try { return [String(item.id), await apiClient.getKnowledgeBaseStats(item.id)] as const; }
        catch { return null; }
      }));
      setStatsById(Object.fromEntries(stats.filter((entry): entry is readonly [string, KnowledgeBaseStats] => entry !== null)));
    }
    catch (error) { setErrorCode(error instanceof ApiClientError ? error.code : "KB_LOAD_FAILED"); setErrorMessage(errorMessage); throw error; }
  }

  useEffect(() => {
    if (!hasAccessToken()) { router.replace("/login"); return; }
    loadKnowledgeBases().catch(() => undefined).finally(() => setLoading(false));
  }, [router]);

  async function handleCreate(request: CreateKnowledgeBaseRequest) {
    try { await apiClient.createKnowledgeBase(request); }
    catch (error) { setErrorCode(error instanceof ApiClientError ? error.code : "KB_CREATE_FAILED"); setErrorMessage("创建失败"); throw error; }
    try { await loadKnowledgeBases("刷新失败"); } catch {}
  }

  if (loading) return <div className="flex flex-1 items-center justify-center"><p className="text-sm text-text-muted">正在加载研究库…</p></div>;

  return (
    <div className="mx-auto max-w-7xl px-6 py-10">
      {/* Header */}
      <div className="mb-2 flex items-end justify-between">
        <div>
          <h1 className="font-serif text-[36px] font-semibold text-[var(--color-accent-deep)] tracking-[-0.01em]">我的研究库</h1>
          <p className="mt-2 text-sm text-text-muted">共 {items.length} 个知识库 · 共 {Object.values(statsById).reduce((sum, stats) => sum + stats.papersTotal, 0)} 篇论文</p>
        </div>
        <KnowledgeBaseCreateDialog
          onCreate={handleCreate}
        />
      </div>

      {errorCode && errorMessage ? <p className="mb-4 text-sm text-danger">{errorMessage}：{errorCode}</p> : null}

      {/* Empty state */}
      {items.length === 0 ? (
        <div className="relative mt-8 flex flex-col items-center justify-center overflow-hidden rounded-lg bg-[var(--color-accent)] px-6 py-20 text-center">
          <svg aria-hidden className="pointer-events-none absolute inset-0 opacity-35" xmlns="http://www.w3.org/2000/svg">
            <defs><pattern id="list-empty-dots" width="14" height="14" patternUnits="userSpaceOnUse"><circle cx="7" cy="7" r="1.5" fill="var(--color-accent-dot)" /></pattern></defs>
            <rect width="100%" height="100%" fill="url(#list-empty-dots)" />
          </svg>
          <div className="relative">
            <h3 className="font-serif text-3xl font-semibold text-[var(--color-accent-deep)]">还没有研究库</h3>
            <p className="mt-3 max-w-md text-sm text-text-muted">创建第一个研究库后，可以上传 PDF 并跟踪解析状态。</p>
          </div>
        </div>
      ) : null}

      {/* Card grid */}
      {items.length > 0 ? (
        <div className="mt-8 grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-3">
          {items.map((kb) => <KbCard key={String(kb.id)} knowledgeBase={kb} stats={statsById[String(kb.id)]} />)}
        </div>
      ) : null}
    </div>
  );
}
