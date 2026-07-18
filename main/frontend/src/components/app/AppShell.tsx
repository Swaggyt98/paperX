import type { ReactNode } from "react";
import Link from "next/link";

type AppShellProps = {
  title: string;
  eyebrow?: string;
  children: ReactNode;
};

export function AppShell({ title, eyebrow, children }: AppShellProps) {
  return (
    <div className="app-shell">
      <aside className="side-nav" aria-label="主导航">
        <Link className="brand" href="/knowledge-bases">
          PaperX
        </Link>
        <nav className="nav-links">
          <Link href="/knowledge-bases">研究库</Link>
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
