import type { HTMLAttributes, ReactNode } from "react";
import { cn } from "./cn";

export type PillTone = "brand" | "success" | "warning" | "danger" | "info" | "neutral";

export interface PillProps extends HTMLAttributes<HTMLSpanElement> {
  tone?: PillTone;
  icon?: ReactNode;
}

const toneClass: Record<PillTone, string> = {
  brand: "bg-brand-soft text-brand",
  success: "bg-[#d1fae5] text-success",
  warning: "bg-[#fef3c7] text-warning",
  danger: "bg-[#fee2e2] text-danger",
  info: "bg-[#dbeafe] text-info",
  neutral: "bg-bg-subtle text-text-muted",
};

export function Pill({ tone = "neutral", icon, className, children, ...rest }: PillProps) {
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1 h-[22px] px-2 rounded-pill text-[11px] font-medium whitespace-nowrap",
        toneClass[tone],
        className
      )}
      {...rest}
    >
      {icon && <span className="inline-flex shrink-0">{icon}</span>}
      <span>{children}</span>
    </span>
  );
}
