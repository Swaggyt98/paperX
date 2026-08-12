"use client";

import { FormEvent, useState } from "react";
import { useRouter } from "next/navigation";
import { apiClient, ApiClientError } from "@/lib/api";
import { setAccessToken, setRefreshToken } from "@/lib/auth";
import { Button, Input } from "@/components/design-system";

export function LoginForm() {
  const router = useRouter();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorCode(null);
    setSubmitting(true);

    try {
      const response = await apiClient.login({ username, password });
      setAccessToken(response.accessToken);
      setRefreshToken(response.refreshToken);
      router.push("/knowledge-bases");
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "LOGIN_FAILED");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form className="flex flex-col gap-3.5" onSubmit={handleSubmit} aria-label="登录表单">
      <Input
        placeholder="用户名"
        value={username}
        onChange={(event) => setUsername(event.target.value)}
        autoComplete="username"
        required
      />
      <Input
        type="password"
        placeholder="密码"
        value={password}
        onChange={(event) => setPassword(event.target.value)}
        autoComplete="current-password"
        required
      />
      {errorCode ? (
        <p className="text-[12px] text-danger" role="alert">
          登录失败：{errorCode}
        </p>
      ) : null}
      <Button type="submit" loading={submitting} size="lg" className="mt-2 w-full !bg-[var(--color-accent-deep)] hover:!bg-brand-hover">
        {submitting ? "登录中…" : "登录"}
      </Button>
    </form>
  );
}
