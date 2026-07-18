"use client";

import { FormEvent, useState } from "react";
import type { CreateKnowledgeBaseRequest } from "@/types";

type KnowledgeBaseCreateDialogProps = {
  onCreate: (request: CreateKnowledgeBaseRequest) => Promise<void>;
};

export function KnowledgeBaseCreateDialog({ onCreate }: KnowledgeBaseCreateDialogProps) {
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [researchArea, setResearchArea] = useState("");
  const [description, setDescription] = useState("");
  const [tags, setTags] = useState("");
  const [domain, setDomain] = useState("computer-science");
  const [visibility, setVisibility] = useState("PRIVATE");
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);

    try {
      await onCreate({
        name,
        researchArea,
        description,
        tags: tags.split(",").map((tag) => tag.trim()).filter(Boolean),
        visibility,
        domain,
      });
      setName("");
      setResearchArea("");
      setDescription("");
      setTags("");
      setDomain("computer-science");
      setVisibility("PRIVATE");
      setOpen(false);
    } catch {
      // The parent renders the backend error code; leave the form ready for retry.
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div>
      <button className="button" type="button" onClick={() => setOpen((value) => !value)}>
        创建知识库
      </button>
      {open ? (
        <form className="panel form-grid" onSubmit={handleSubmit}>
          <label>
            名称
            <input className="input" value={name} onChange={(event) => setName(event.target.value)} required />
          </label>
          <label>
            研究方向
            <input className="input" value={researchArea} onChange={(event) => setResearchArea(event.target.value)} required />
          </label>
          <label>
            描述
            <textarea className="input" value={description} onChange={(event) => setDescription(event.target.value)} required />
          </label>
          <label>
            标签
            <input className="input" value={tags} onChange={(event) => setTags(event.target.value)} />
          </label>
          <label>
            可见性
            <select className="input" value={visibility} onChange={(event) => setVisibility(event.target.value)}>
              <option value="PRIVATE">PRIVATE</option>
            </select>
          </label>
          <label>
            领域
            <input className="input" value={domain} onChange={(event) => setDomain(event.target.value)} required />
          </label>
          <button className="button" type="submit" disabled={submitting}>
            保存知识库
          </button>
        </form>
      ) : null}
    </div>
  );
}
