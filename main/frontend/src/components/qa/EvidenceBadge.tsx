import type { EvidenceLevel } from "@/types";

const LABELS: Record<EvidenceLevel, string> = {
  HIGH: "HIGH · 高证据",
  MEDIUM: "MEDIUM · 中等证据",
  LOW: "LOW · 有限证据",
};

export function EvidenceBadge({ level }: { level: EvidenceLevel }) {
  return <span className={`evidence-badge evidence-${level.toLowerCase()}`}>{LABELS[level]}</span>;
}
