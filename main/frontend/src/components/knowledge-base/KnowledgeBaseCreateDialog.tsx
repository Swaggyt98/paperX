"use client";

import { FormEvent, useState } from "react";
import { Button, Dialog } from "@/components/design-system";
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
      <Button size="lg" className="!h-10 shadow-sm" onClick={() => setOpen(true)}>创建知识库</Button>
      <Dialog
        open={open}
        onClose={() => setOpen(false)}
        width={512}
        title={<div><h2 className="font-serif text-xl font-semibold text-accent-deep">创建知识库</h2><p className="mt-1 text-sm font-normal text-text-muted">整理一个清晰的研究主题与论文集合。</p></div>}
      >
          <form onSubmit={handleSubmit}>
            <div className="grid gap-4 sm:grid-cols-2">
              <label className="grid gap-1.5 text-sm font-medium text-text">名称<input className="input" value={name} onChange={(event) => setName(event.target.value)} required /></label>
              <label className="grid gap-1.5 text-sm font-medium text-text">研究方向<input className="input" value={researchArea} onChange={(event) => setResearchArea(event.target.value)} required /></label>
              <label className="grid gap-1.5 text-sm font-medium text-text sm:col-span-2">描述<textarea className="input min-h-24 resize-y" value={description} onChange={(event) => setDescription(event.target.value)} required /></label>
              <label className="grid gap-1.5 text-sm font-medium text-text">标签<input className="input" value={tags} onChange={(event) => setTags(event.target.value)} placeholder="用逗号分隔" /></label>
              <label className="grid gap-1.5 text-sm font-medium text-text">领域<input className="input" value={domain} onChange={(event) => setDomain(event.target.value)} required /></label>
              <label className="grid gap-1.5 text-sm font-medium text-text">可见性<select className="input" value={visibility} onChange={(event) => setVisibility(event.target.value)}><option value="PRIVATE">私有</option></select></label>
            </div>
            <div className="mt-6 flex justify-end gap-2">
              <Button variant="outline" onClick={() => setOpen(false)}>取消</Button>
              <Button type="submit" loading={submitting}>{submitting ? "创建中…" : "保存知识库"}</Button>
            </div>
          </form>
      </Dialog>
    </div>
  );
}
