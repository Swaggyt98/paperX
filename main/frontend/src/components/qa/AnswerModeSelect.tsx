import type { AnswerMode } from "@/types";

const OPTIONS: Array<{ value: AnswerMode; label: string }> = [
  { value: "concise", label: "简洁回答" },
  { value: "detailed", label: "详细回答" },
  { value: "academic", label: "学术严谨" },
  { value: "table_compare", label: "表格对比" },
  { value: "review", label: "综述式回答" },
  { value: "experiment_design", label: "实验设计建议" },
  { value: "evidence_only", label: "只返回引用证据" },
];

type AnswerModeSelectProps = {
  value: AnswerMode;
  disabled?: boolean;
  onChange: (mode: AnswerMode) => void;
};

export function AnswerModeSelect({ value, disabled, onChange }: AnswerModeSelectProps) {
  return (
    <label className="qa-mode-select">
      <span>回答模式</span>
      <select
        aria-label="回答模式"
        className="input"
        disabled={disabled}
        value={value}
        onChange={(event) => onChange(event.target.value as AnswerMode)}
      >
        {OPTIONS.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </label>
  );
}
