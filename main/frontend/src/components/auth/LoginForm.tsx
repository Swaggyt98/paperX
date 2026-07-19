"use client";

import { FormEvent, useState } from "react";
import { useRouter } from "next/navigation";
import { apiClient, ApiClientError } from "@/lib/api";
import { setAccessToken, setRefreshToken } from "@/lib/auth";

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
    <form className="login-form" onSubmit={handleSubmit}>
      <label>
        用户名
        <input className="input" value={username} onChange={(event) => setUsername(event.target.value)} />
      </label>
      <label>
        密码
        <input className="input" type="password" value={password} onChange={(event) => setPassword(event.target.value)} />
      </label>
      {errorCode ? <p className="error-text">登录失败：{errorCode}</p> : null}
      <button className="button" type="submit" disabled={submitting}>
        {submitting ? "登录中" : "登录"}
      </button>
    </form>
  );
}
