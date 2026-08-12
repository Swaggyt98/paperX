import { LoginForm } from "@/components/auth/LoginForm";

/**
 * Elicit-style login page: soft mint background with dot-grid texture,
 * centered white card with serif branding.
 */
export default function LoginPage() {
  return (
    <main className="relative flex min-h-screen items-center justify-center overflow-hidden bg-[var(--color-accent)] px-4">
      {/* Dot-grid background pattern */}
      <svg
        aria-hidden
        className="pointer-events-none absolute inset-0 opacity-40 [mask-image:linear-gradient(135deg,#000_0%,transparent_42%)]"
        xmlns="http://www.w3.org/2000/svg"
      >
        <defs>
          <pattern id="login-dots" width="12" height="12" patternUnits="userSpaceOnUse">
            <circle cx="6" cy="6" r="1.5" fill="var(--color-accent-dot)" />
          </pattern>
        </defs>
        <rect width="100%" height="100%" fill="url(#login-dots)" />
      </svg>

      {/* Card */}
      <div className="relative z-10 w-full max-w-[420px] rounded-[var(--radius-lg)] bg-bg-elevated p-8 shadow-md sm:p-12">
        <div className="mb-8 text-center">
          <h1 className="font-serif text-[48px] leading-none font-semibold text-[var(--color-accent-deep)]">
            PaperX
          </h1>
          <p className="mt-2 font-serif text-sm text-text-muted">
            AI 科研助手 · 论文管理 + 可溯源问答
          </p>
        </div>
        <LoginForm />
        <div className="mt-7 border-t border-border pt-4 text-center text-xs text-text-muted">
          登录即同意《用户协议》与《隐私政策》
        </div>
      </div>
    </main>
  );
}
