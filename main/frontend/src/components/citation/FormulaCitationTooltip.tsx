import katex from "katex";
import "katex/dist/katex.min.css";
import type { ParsedFormula } from "@/types";

export function FormulaCitationTooltip({ formula }: { formula: ParsedFormula }) {
  if (!formula.latex) {
    return <div className="text-xs text-gray-500">LaTeX 提取失败，仅记录位置。</div>;
  }
  const html = katex.renderToString(formula.latex, {
    throwOnError: false,
    displayMode: formula.displayMode === "display",
  });
  return <div className="text-sm" dangerouslySetInnerHTML={{ __html: html }} />;
}
