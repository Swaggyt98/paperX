import type { PaperStatus } from "@/types";

const labels: Record<PaperStatus, string> = {
  PROCESSING: "解析中",
  PARSED: "已解析",
  FAILED: "解析失败",
};

export function PaperStatusBadge({ status }: { status: PaperStatus }) {
  return <span className={`status-badge status-${status.toLowerCase()}`}>{labels[status]}</span>;
}
