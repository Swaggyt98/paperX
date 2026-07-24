"use client";

import { useEffect } from "react";
import { useParams, useRouter } from "next/navigation";
import type { Id } from "@/types";

export default function KnowledgeBaseQaPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const kbId = params.id as Id;

  useEffect(() => {
    router.replace("/ai-chat?kbId=" + kbId);
  }, [kbId, router]);

  return <p>正在进入 AI 对话区</p>;
}