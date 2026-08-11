import { forwardRef, type HTMLAttributes, type ReactNode } from "react";
import { cn } from "./cn";

export interface CardProps extends HTMLAttributes<HTMLDivElement> {
  hoverable?: boolean;
  padding?: "none" | "sm" | "md" | "lg";
  children?: ReactNode;
}

const padClass = {
  none: "",
  sm: "p-3",
  md: "p-4",
  lg: "p-6",
};

export const Card = forwardRef<HTMLDivElement, CardProps>(function Card(
  { hoverable, padding = "md", className, children, ...rest },
  ref
) {
  return (
    <div
      ref={ref}
      className={cn(
        "bg-bg-elevated border border-border rounded-lg shadow-[var(--shadow-md)] transition-shadow",
        hoverable && "hover:border-brand hover:-translate-y-0.5 cursor-pointer",
        padClass[padding],
        className
      )}
      {...rest}
    >
      {children}
    </div>
  );
});
