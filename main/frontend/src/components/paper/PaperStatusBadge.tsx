import type { PaperStatus } from "@/types";

const labels: Record<PaperStatus, string> = {
  PROCESSING: "解析中",
  PARSED: "已解析",
  FAILED: "解析失败",
};

export function PaperStatusBadge({ status }: { status: PaperStatus }) {
  const tone = {
    PROCESSING: "border-amber-200 bg-amber-50 text-amber-700",
    PARSED: "border-emerald-200 bg-emerald-50 text-emerald-700",
    FAILED: "border-red-200 bg-red-50 text-red-700",
  }[status];

  return (
    <span className={`inline-flex h-6 items-center rounded-full border px-2.5 text-xs font-medium ${tone}`}>
      {labels[status]}
    </span>
  );
}
