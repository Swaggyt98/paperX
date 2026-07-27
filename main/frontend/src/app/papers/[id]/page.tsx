"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";
import { apiClient } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, PaperDetailResponse } from "@/types";

function positivePage(value: string | null): number | null {
  if (!value) return null;
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

export default function PaperDetailPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const searchParams = useSearchParams();
  const paperId = params.id as Id;
  const targetPageNo = positivePage(searchParams.get("page"));
  const targetParagraphId = searchParams.get("paragraphId");
  const [detail, setDetail] = useState<PaperDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    let cancelled = false;
    apiClient
      .getPaperDetail(paperId)
      .then((paperDetail) => {
        if (cancelled) return;
        setDetail(paperDetail);
        setErrorCode(null);
      })
      .catch(() => {
        if (!cancelled) setErrorCode("PAPER_DETAIL_LOAD_FAILED");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [paperId, router]);

  return (
    <AppShell title="论文详情" eyebrow={`Paper ${paperId}`}>
      {loading ? <p>正在加载论文详情</p> : null}
      {errorCode ? <p className="error-text">加载论文详情失败：{errorCode}</p> : null}
      {detail ? (
        <PaperReaderLayout detail={detail} targetPageNo={targetPageNo} targetParagraphId={targetParagraphId} />
      ) : null}
    </AppShell>
  );
}
