"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { KnowledgeBaseCreateDialog } from "@/components/knowledge-base/KnowledgeBaseCreateDialog";
import { KnowledgeBaseList } from "@/components/knowledge-base/KnowledgeBaseList";
import { KnowledgeBaseSummary } from "@/components/knowledge-base/KnowledgeBaseSummary";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { CreateKnowledgeBaseRequest, KnowledgeBase } from "@/types";

export default function KnowledgeBasesPage() {
  const router = useRouter();
  const [items, setItems] = useState<KnowledgeBase[]>([]);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  async function loadKnowledgeBases() {
    setErrorCode(null);
    const response = await apiClient.listKnowledgeBases();
    setItems(response.list);
  }

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadKnowledgeBases()
      .catch((error) => setErrorCode(error instanceof ApiClientError ? error.code : "KB_LOAD_FAILED"))
      .finally(() => setLoading(false));
  }, [router]);

  async function handleCreate(request: CreateKnowledgeBaseRequest) {
    setErrorCode(null);

    try {
      await apiClient.createKnowledgeBase(request);
      await loadKnowledgeBases();
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "KB_CREATE_FAILED");
      throw error;
    }
  }

  return (
    <AppShell title="我的研究库" eyebrow="Knowledge bases">
      <section className="toolbar">
        <KnowledgeBaseSummary total={items.length} />
        <KnowledgeBaseCreateDialog onCreate={handleCreate} />
      </section>
      {loading ? <p>正在加载研究库</p> : null}
      {errorCode ? <p className="error-text">加载失败：{errorCode}</p> : null}
      {!loading && !errorCode ? <KnowledgeBaseList items={items} /> : null}
    </AppShell>
  );
}
