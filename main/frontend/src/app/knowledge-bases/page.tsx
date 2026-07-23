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
  const [deleting, setDeleting] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function loadKnowledgeBases(errorMessage = "加载失败") {
    setErrorCode(null);
    setErrorMessage(null);
    try {
      const response = await apiClient.listKnowledgeBases();
      setItems(response.list);
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "KB_LOAD_FAILED");
      setErrorMessage(errorMessage);
      throw error;
    }
  }

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadKnowledgeBases()
      .catch(() => undefined)
      .finally(() => setLoading(false));
  }, [router]);

  async function handleCreate(request: CreateKnowledgeBaseRequest) {
    try {
      await apiClient.createKnowledgeBase(request);
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "KB_CREATE_FAILED");
      setErrorMessage("创建失败");
      throw error;
    }

    try {
      await loadKnowledgeBases("刷新失败");
    } catch {
      // The mutation succeeded; the page keeps the separate refresh error visible.
    }
  }

  async function handleDelete(kbId: KnowledgeBase["id"]) {
    setDeleting(true);
    setErrorCode(null);
    setErrorMessage(null);
    try {
      await apiClient.deleteKnowledgeBase(kbId);
      setItems((current) => current.filter((kb) => kb.id !== kbId));
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "KB_DELETE_FAILED");
      setErrorMessage("删除失败");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <AppShell title="我的研究库" eyebrow="Knowledge bases">
      <section className="toolbar">
        <KnowledgeBaseSummary total={items.length} />
        <KnowledgeBaseCreateDialog onCreate={handleCreate} />
      </section>
      {loading ? <p>正在加载研究库</p> : null}
      {errorCode && errorMessage ? <p className="error-text">{errorMessage}：{errorCode}</p> : null}
      {!loading ? <KnowledgeBaseList items={items} deleting={deleting} onDelete={handleDelete} /> : null}
    </AppShell>
  );
}
