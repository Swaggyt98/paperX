"use client";

import { useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AdminBuiltinKnowledgeBaseResponse } from "@/types";

export function AdminBuiltinKbPanel() {
  const [name, setName] = useState("");
  const [researchArea, setResearchArea] = useState("");
  const [description, setDescription] = useState("");
  const [domain, setDomain] = useState("computer-science");
  const [tagsText, setTagsText] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [created, setCreated] = useState<AdminBuiltinKnowledgeBaseResponse | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function handleSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!name.trim()) {
      setErrorCode("ADMIN_BUILTIN_INVALID");
      setErrorMessage("请输入知识库名称");
      return;
    }
    setSubmitting(true);
    setErrorCode(null);
    setErrorMessage(null);
    const tags = tagsText
      .split(",")
      .map((tag) => tag.trim())
      .filter((tag) => tag.length > 0);
    try {
      const response = await apiClient.createAdminBuiltinKnowledgeBase({
        name: name.trim(),
        researchArea: researchArea.trim(),
        description: description.trim(),
        tags,
        domain: domain.trim() || "computer-science",
      });
      setCreated(response);
      setName("");
      setResearchArea("");
      setDescription("");
      setTagsText("");
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "ADMIN_BUILTIN_FAILED");
      setErrorMessage("创建内置知识库失败");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="panel">
      <header className="panel-header">
        <h2>内置知识库</h2>
      </header>
      {errorCode ? (
        <p className="error-text">
          {errorMessage}：{errorCode}
        </p>
      ) : null}
      {created ? (
        <p className="success-text">
          已创建 #{created.id} · {created.name}（{created.isBuiltin ? "内置" : "用户"}）
        </p>
      ) : null}
      <form className="admin-form" onSubmit={handleSubmit}>
        <label>
          名称
          <input
            type="text"
            value={name}
            onChange={(event) => setName(event.target.value)}
            required
          />
        </label>
        <label>
          研究领域
          <input
            type="text"
            value={researchArea}
            onChange={(event) => setResearchArea(event.target.value)}
          />
        </label>
        <label>
          领域标识
          <input
            type="text"
            value={domain}
            onChange={(event) => setDomain(event.target.value)}
          />
        </label>
        <label>
          描述
          <textarea
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            rows={3}
          />
        </label>
        <label>
          标签（逗号分隔）
          <input
            type="text"
            value={tagsText}
            onChange={(event) => setTagsText(event.target.value)}
            placeholder="例如：default, cs, llm"
          />
        </label>
        <button type="submit" disabled={submitting}>
          {submitting ? "提交中..." : "创建内置知识库"}
        </button>
      </form>
    </section>
  );
}
