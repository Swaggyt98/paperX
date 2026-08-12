"use client";

import { useState, useRef, useEffect } from "react";
import { usePathname, useRouter } from "next/navigation";
import Link from "next/link";

const NAV_ITEMS = [
  { label: "研究库", href: "/knowledge-bases", icon: "i-book" },
  { label: "AI 对话区", href: "/ai-chat", icon: "i-chat" },
  { label: "论文", href: "/papers", icon: "i-doc" },
  { label: "后台", href: "/admin", icon: "i-admin" },
] as const;

export function TopNav() {
  const pathname = usePathname();
  const router = useRouter();
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);

  const isLogin = pathname === "/login";

  function handleLogout() {
    localStorage.removeItem("paperx.accessToken");
    localStorage.removeItem("paperx.refreshToken");
    router.push("/login");
  }

  useEffect(() => {
    if (isLogin) return;
    function onClick(event: MouseEvent) {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setMenuOpen(false);
      }
    }
    if (menuOpen) document.addEventListener("click", onClick);
    return () => document.removeEventListener("click", onClick);
  }, [menuOpen, isLogin]);

  if (isLogin) return null;

  return (
    <nav className="sticky top-0 z-50 flex h-14 items-center gap-8 border-b border-border bg-bg px-6">
      <Link href="/knowledge-bases" className="shrink-0 no-underline">
        <span className="font-serif text-[22px] font-semibold text-[var(--color-accent-deep)]">
          PaperX
        </span>
      </Link>

      <div className="flex gap-6">
        {NAV_ITEMS.map(({ label, href, icon }) => {
          const active = pathname.startsWith(href);
          return (
            <Link
              key={href}
              href={href}
              className={
                "flex items-center gap-1.5 px-0 py-0 text-sm font-medium transition-colors " +
                (active
                  ? "border-b-2 border-brand text-text"
                  : "border-b-2 border-transparent text-text-muted hover:text-text")
              }
            >
              <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                {icon === "i-book" && <><path d="M4 4.5A2.5 2.5 0 0 1 6.5 2H20v18H6.5A2.5 2.5 0 0 1 4 17.5v-13z"/><path d="M4 17.5A2.5 2.5 0 0 1 6.5 15H20"/></>}
                {icon === "i-chat" && <path d="M21 12c0 4.418-4.03 8-9 8a9.86 9.86 0 0 1-4.255-.949L3 20l1.395-3.72C3.512 15.042 3 13.574 3 12c0-4.418 4.03-8 9-8s9 3.582 9 8z"/>}
                {icon === "i-doc" && <><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="M8 13h8M8 17h6"/></>}
                {icon === "i-admin" && <><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z"/></>}
              </svg>
              {label}
            </Link>
          );
        })}
      </div>

      <div className="flex-1" />

      <div className="hidden sm:flex items-center gap-1.5 h-8 px-3 border border-border-strong rounded-sm bg-bg">
        <svg className="h-3.5 w-3.5 text-text-muted" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
          <circle cx="11" cy="11" r="8"/><path d="m21 21-4.35-4.35"/>
        </svg>
        <input className="border-none outline-none text-[13px] w-40 bg-transparent text-text placeholder:text-text-muted" placeholder="搜索论文 / 知识库" />
      </div>

      <div className="relative" ref={menuRef}>
        <button
          onClick={() => setMenuOpen((v) => !v)}
          className="flex h-8 w-8 items-center justify-center rounded-full bg-gradient-to-br from-brand to-purple-400 text-[13px] font-medium text-white"
          aria-label="用户菜单"
        >
          研
        </button>
        {menuOpen && (
          <div className="absolute right-0 top-full mt-2 w-36 rounded-md border border-border bg-bg-elevated py-1 shadow-lg">
            <button onClick={() => { router.push("/admin"); setMenuOpen(false); }} className="block w-full px-3 py-2 text-left text-sm text-text transition-colors hover:bg-brand-soft">设置</button>
            <button onClick={handleLogout} className="block w-full px-3 py-2 text-left text-sm text-danger transition-colors hover:bg-danger/5">退出</button>
          </div>
        )}
      </div>
    </nav>
  );
}