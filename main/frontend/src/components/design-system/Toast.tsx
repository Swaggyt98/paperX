"use client";

import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from "react";
import { cn } from "./cn";

export type ToastTone = "success" | "warning" | "danger" | "info";

export interface ToastItem {
  id: number;
  tone: ToastTone;
  message: string;
}

interface ToastApi {
  show: (message: string, tone?: ToastTone) => void;
}

const ToastContext = createContext<ToastApi | null>(null);

export function useToast(): ToastApi {
  const ctx = useContext(ToastContext);
  if (!ctx) throw new Error("useToast must be used inside ToastProvider");
  return ctx;
}

const toneStyle: Record<ToastTone, { ring: string; bar: string }> = {
  success: { ring: "border-success/40", bar: "bg-success" },
  warning: { ring: "border-warning/40", bar: "bg-warning" },
  danger: { ring: "border-danger/40", bar: "bg-danger" },
  info: { ring: "border-info/40", bar: "bg-info" },
};

export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<ToastItem[]>([]);

  const show = useCallback((message: string, tone: ToastTone = "info") => {
    const id = Date.now() + Math.random();
    setItems((prev) => [...prev, { id, tone, message }]);
    setTimeout(() => {
      setItems((prev) => prev.filter((t) => t.id !== id));
    }, 3000);
  }, []);

  const api = useMemo(() => ({ show }), [show]);

  return (
    <ToastContext.Provider value={api}>
      {children}
      <div className="fixed top-4 right-4 z-50 flex flex-col gap-2 max-w-sm">
        {items.map((t) => (
          <div
            key={t.id}
            className={cn(
              "bg-bg-elevated border rounded-md shadow-[var(--shadow-lg)] px-4 py-3 flex items-center gap-3 text-sm text-text",
              toneStyle[t.tone].ring
            )}
            role="status"
          >
            <span className={cn("w-1 self-stretch rounded-full", toneStyle[t.tone].bar)} aria-hidden />
            <span>{t.message}</span>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  );
}

// Re-export so existing default-import patterns keep working.
export { ToastProvider as Toast };
