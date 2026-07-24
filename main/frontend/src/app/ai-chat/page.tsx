"use client";

import { useEffect, useMemo, useState } from "react";
import { Suspense } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { KnowledgeBaseSelector } from "@/components/qa/KnowledgeBaseSelector";
import { QaWorkspace } from "@/components/qa/QaWorkspace";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, KnowledgeBase } from "@/types";

function AiChatPageInner() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const initialKbId = searchParams.get("kbId");
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBase[]>([]);
  const [selectedKbId, setSelectedKbId] = useState<Id | null>(initialKbId);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }
    let cancelled = false;
    apiClient
      .listKnowledgeBases()
      .then((response) => {
        if (cancelled) return;
        setKnowledgeBases(response.list);
        const exists = initialKbId && response.list.some((kb) => String(kb.id) === String(initialKbId));
        setSelectedKbId(exists ? initialKbId : null);
        setErrorCode(initialKbId && !exists ? "KB_NOT_FOUND" : null);
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorCode(error instanceof ApiClientError ? error.code : "KB_LIST_LOAD_FAILED");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [initialKbId, router]);

  const selectedKb = useMemo(
    () => knowledgeBases.find((kb) => String(kb.id) === String(selectedKbId)) ?? null,
    [knowledgeBases, selectedKbId],
  );

  return (
    <AppShell title="AI 对话区" eyebrow="Grounded chat">
      <div className="ai-chat-page">
        {loading ? <p>正在加载知识库</p> : null}
        {errorCode ? <p className="error-text" role="alert">{errorCode === "KB_NOT_FOUND" ? "无法访问该知识库，请重新选择" : errorCode}</p> : null}
        <KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={selectedKbId} onSelect={setSelectedKbId} />
        {selectedKb ? (
          <section className="ai-chat-active">
            <header className="ai-chat-heading">
              <span className="eyebrow">当前知识库</span>
              <h2>{selectedKb.name}</h2>
            </header>
            <QaWorkspace kbId={selectedKb.id} />
          </section>
        ) : knowledgeBases.length > 0 ? (
          <section className="panel ai-chat-empty">
            <h2>选择知识库后开始提问</h2>
            <p>AI 对话区只基于你选中的个人知识库回答。</p>
          </section>
        ) : null}
      </div>
    </AppShell>
  );
}

export default function AiChatPage() {
  return (
    <Suspense fallback={<p>正在加载 AI 对话区</p>}>
      <AiChatPageInner />
    </Suspense>
  );
}
