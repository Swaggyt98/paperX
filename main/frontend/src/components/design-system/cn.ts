import { clsx, type ClassValue } from "clsx";

/** Tailwind-aware class joiner (clsx only — no tailwind-merge dependency). */
export function cn(...inputs: ClassValue[]): string {
  return clsx(inputs);
}
