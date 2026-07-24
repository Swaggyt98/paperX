"use client";

import { useEffect, useState, type ReactNode } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { AUTH_UNAUTHORIZED_EVENT, hasAccessToken } from "@/lib/auth";

type AppShellProps = {
  title: string;
  eyebrow?: string;
  children: ReactNode;
};

export function AppShell({ title, eyebrow, children }: AppShellProps) {
  const router = useRouter();
  const [authorized, setAuthorized] = useState(false);

  useEffect(() => {
    function redirectToLogin() {
      setAuthorized(false);
      router.replace("/login");
    }

    if (!hasAccessToken()) {
      redirectToLogin();
    } else {
      setAuthorized(true);
    }

    window.addEventListener(AUTH_UNAUTHORIZED_EVENT, redirectToLogin);
    return () => window.removeEventListener(AUTH_UNAUTHORIZED_EVENT, redirectToLogin);
  }, [router]);

  if (!authorized) {
    return null;
  }

  return (
    <div className="app-shell">
      <aside className="side-nav" aria-label="主导航">
        <Link className="brand" href="/knowledge-bases">
          PaperX
        </Link>
        <nav className="nav-links">
          <Link href="/knowledge-bases">研究库</Link>
          <Link href="/ai-chat">AI 对话区</Link>
          <Link href="/papers">论文</Link>
          <Link href="/admin">后台</Link>
        </nav>
      </aside>
      <div className="app-main">
        <header className="context-bar">
          {eyebrow ? <span>{eyebrow}</span> : null}
          <h1>{title}</h1>
        </header>
        <main className="workspace">{children}</main>
      </div>
    </div>
  );
}