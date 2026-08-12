"use client";

import { useEffect, useMemo, useState } from "react";
import { Suspense } from "react";
import { useRouter, useSearchParams } from "next/navigation";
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
    if (!hasAccessToken()) { router.replace("/login"); return; }
    let cancelled = false;
    apiClient.listKnowledgeBases()
      .then((response) => {
        if (cancelled) return;
        setKnowledgeBases(response.list);
        const exists = initialKbId && response.list.some((kb) => String(kb.id) === String(initialKbId));
        setSelectedKbId(exists ? initialKbId : null);
        setErrorCode(initialKbId && !exists ? "KB_NOT_FOUND" : null);
      })
      .catch((error) => { if (!cancelled) setErrorCode(error instanceof ApiClientError ? error.code : "KB_LIST_LOAD_FAILED"); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [initialKbId, router]);

  const selectedKb = useMemo(
    () => knowledgeBases.find((kb) => String(kb.id) === String(selectedKbId)) ?? null,
    [knowledgeBases, selectedKbId],
  );

  if (loading) {
    return (
      <div className="flex flex-1 items-center justify-center bg-[#fafafa]">
        <p className="text-sm text-text-muted">正在加载 AI 对话区…</p>
      </div>
    );
  }

  if (errorCode) {
    return (
      <div className="flex flex-1 items-center justify-center bg-[#fafafa]">
        <p className="text-sm text-danger">{errorCode === "KB_NOT_FOUND" ? "无法访问该知识库" : errorCode}</p>
      </div>
    );
  }

  if (!selectedKb) {
    return (
      <div className="flex flex-1 flex-col items-center justify-center gap-3 bg-[#fafafa] px-4 text-center">
        <span className="text-4xl leading-none">📖</span>
        <h2 className="font-serif text-xl font-semibold text-text">你想了解什么？</h2>
        <p className="max-w-md text-sm text-text-muted">在上方选择一个知识库，然后基于论文原文提问</p>
        <KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={selectedKbId} onSelect={setSelectedKbId} />
      </div>
    );
  }

  return (
    <div className="flex flex-1 min-h-0 flex-col">
      <div className="flex flex-1 min-w-0 flex-col bg-gradient-to-b from-[#fafafa] via-[#f3f0fc]/60 to-[#fafafa]">
        {/* Status bar */}
        <div className="flex h-14 items-center gap-3 border-b border-border bg-white/85 px-6 backdrop-blur">
          <span className="inline-flex items-center gap-1.5 h-8 px-3.5 rounded-full border border-border bg-bg text-[13px] cursor-pointer">
            <span className="h-1.5 w-1.5 rounded-full bg-brand" />证据 + 引用 · STRICT
          </span>
          <span className="inline-flex items-center gap-1.5 h-8 px-3.5 rounded-full border border-border bg-bg text-[13px] cursor-pointer">温度 0</span>
          <div className="flex-1" />
          <span className="text-[13px] text-text-muted">知识库 · <b className="font-semibold text-text">{selectedKb.name}</b></span>
        </div>

        {/* Chat area */}
        <div className="flex flex-1 min-h-0">
          <QaWorkspace
            kbId={selectedKb.id}
            sidebarHeader={<KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={selectedKbId} onSelect={setSelectedKbId} />}
          />
        </div>
      </div>
    </div>
  );
}

export default function AiChatPage() {
  return (
    <Suspense fallback={
      <div className="flex flex-1 items-center justify-center bg-[#fafafa]">
        <p className="text-sm text-text-muted">正在加载 AI 对话区…</p>
      </div>
    }>
      <AiChatPageInner />
    </Suspense>
  );
}
