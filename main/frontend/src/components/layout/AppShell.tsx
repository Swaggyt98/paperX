"use client";

import { useEffect, useState, type ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { AUTH_UNAUTHORIZED_EVENT, hasAccessToken } from "@/lib/auth";
import { TopNav } from "./TopNav";

/**
 * AppShell wraps every authenticated page with the top navigation bar.
 * TopNav is a client component that returns null on /login so the login
 * page can keep its own full-bleed Elicit-style layout.
 *
 * <main> must itself be a flex column container so that page-level
 * wrappers using lex-1 min-h-0 (e.g. the AI chat workspace) can
 * actually fill the remaining viewport height after the fixed TopNav.
 */
export function AppShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const isLogin = pathname === "/login";
  const [authorized, setAuthorized] = useState(isLogin);

  useEffect(() => {
    function redirectToLogin() {
      setAuthorized(false);
      router.replace("/login");
    }

    if (isLogin) {
      setAuthorized(true);
      return;
    }

    if (hasAccessToken()) setAuthorized(true);
    else redirectToLogin();

    window.addEventListener(AUTH_UNAUTHORIZED_EVENT, redirectToLogin);
    return () => window.removeEventListener(AUTH_UNAUTHORIZED_EVENT, redirectToLogin);
  }, [isLogin, pathname, router]);

  if (!authorized && !isLogin) return null;

  return (
    <div className="flex min-h-screen flex-col bg-[#fafafa] text-text">
      <TopNav />
      <main className="flex flex-1 flex-col">{children}</main>
    </div>
  );
}
