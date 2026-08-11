import { forwardRef, type InputHTMLAttributes, type ReactNode } from "react";
import { cn } from "./cn";

export interface InputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, "prefix" | "suffix"> {
  error?: boolean;
  prefix?: ReactNode;
  suffix?: ReactNode;
  inputClassName?: string;
}

export const Input = forwardRef<HTMLInputElement, InputProps>(function Input(
  { error, prefix, suffix, className, inputClassName, ...rest },
  ref
) {
  return (
    <div
      className={cn(
        "flex items-center gap-2 h-10 px-3 bg-bg border rounded-sm transition-colors",
        error
          ? "border-danger focus-within:ring-2 focus-within:ring-danger/20"
          : "border-border-strong focus-within:border-brand focus-within:ring-2 focus-within:ring-brand/15",
        className
      )}
    >
      {prefix && <span className="text-text-muted shrink-0 inline-flex">{prefix}</span>}
      <input
        ref={ref}
        className={cn(
          "flex-1 bg-transparent outline-none text-sm text-text placeholder:text-text-muted/70",
          inputClassName
        )}
        {...rest}
      />
      {suffix && <span className="text-text-muted shrink-0 inline-flex">{suffix}</span>}
    </div>
  );
});
