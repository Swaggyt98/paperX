"use client";

import { useParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { QaWorkspace } from "@/components/qa/QaWorkspace";
import type { Id } from "@/types";

export default function KnowledgeBaseQaPage() {
  const params = useParams<{ id: string }>();
  const kbId = params.id as Id;

  return (
    <AppShell title="研究问答" eyebrow={`Knowledge base ${kbId}`}>
      <QaWorkspace kbId={kbId} />
    </AppShell>
  );
}
