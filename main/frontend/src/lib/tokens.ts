/**
 * Design tokens — mirrors @theme block in src/app/globals.css.
 * Use these for inline styles, JS-computed styles, or non-Tailwind contexts.
 */
export const colors = {
  brand: "#7c3aed",
  brandHover: "#6d28d9",
  brandSoft: "#f3eefe",
  accent: "#d6f5e6",
  accentDeep: "#003c2f",
  accentDot: "#0a3d2e",
  graphNode: "#1f4e4a",
  graphEdge: "#b8d4d1",
  graphBg: "#fafbfa",
  success: "#2f855a",
  warning: "#b7791f",
  danger: "#c53030",
  info: "#3182ce",
  bg: "#ffffff",
  bgSubtle: "#f8f8fa",
  bgElevated: "#ffffff",
  bgDark: "#0d0d0d",
  border: "#e5e7eb",
  borderStrong: "#d1d5db",
  text: "#1f2937",
  textMuted: "#6b7280",
  textOnDark: "#f3f4f6",
} as const;

export const radius = {
  sm: "6px",
  md: "10px",
  lg: "16px",
  pill: "9999px",
} as const;

export const font = {
  serif: '"Source Han Serif SC","Noto Serif SC","Songti SC","SimSun","Newsreader",serif',
  sans: '"PingFang SC","Microsoft YaHei","Source Han Sans SC","Noto Sans SC","Inter",sans-serif',
  mono: '"JetBrains Mono","Menlo","Cascadia Code",monospace',
} as const;

export const shadow = {
  sm: "0 1px 2px rgba(0,0,0,.04)",
  md: "0 4px 12px rgba(0,0,0,.06)",
  lg: "0 12px 32px rgba(0,0,0,.10)",
  glow: "0 0 60px rgba(124,58,237,.20)",
} as const;
