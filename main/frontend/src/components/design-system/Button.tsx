import { forwardRef, type ButtonHTMLAttributes, type ReactNode } from "react";
import { cn } from "./cn";

export type ButtonVariant = "primary" | "outline" | "ghost" | "danger" | "dark";
export type ButtonSize = "sm" | "md" | "lg";

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  size?: ButtonSize;
  loading?: boolean;
  iconLeft?: ReactNode;
  iconRight?: ReactNode;
}

const variantClass: Record<ButtonVariant, string> = {
  primary: "bg-brand text-white border border-brand hover:bg-brand-hover",
  outline: "bg-bg text-text border border-border-strong hover:border-brand",
  ghost: "bg-brand-soft text-brand border border-transparent hover:bg-brand-soft/80",
  danger: "bg-danger text-white border border-danger hover:opacity-90",
  dark: "bg-bg-dark text-text-on-dark border border-bg-dark hover:opacity-90",
};

const sizeClass: Record<ButtonSize, string> = {
  sm: "h-8 px-3 text-[13px] rounded-md gap-1.5",
  md: "h-9 px-4 text-sm rounded-md gap-2",
  lg: "h-11 px-5 text-base rounded-md gap-2",
};

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(function Button(
  { variant = "primary", size = "md", loading, disabled, iconLeft, iconRight, className, children, type, ...rest },
  ref
) {
  return (
    <button
      ref={ref}
      type={type ?? "button"}
      disabled={disabled || loading}
      className={cn(
        "inline-flex items-center justify-center font-medium transition-colors",
        "focus:outline-none focus-visible:ring-2 focus-visible:ring-brand focus-visible:ring-offset-1",
        "disabled:opacity-50 disabled:cursor-not-allowed",
        variantClass[variant],
        sizeClass[size],
        className
      )}
      {...rest}
    >
      {iconLeft && <span className="shrink-0 inline-flex">{iconLeft}</span>}
      <span>{children}</span>
      {iconRight && <span className="shrink-0 inline-flex">{iconRight}</span>}
    </button>
  );
});
