import Link from "next/link";

export default function PapersPage() {
  return (
    <div className="mx-auto max-w-3xl px-6 py-16 text-center">
      <h1 className="font-serif text-3xl font-semibold text-text">论文</h1>
      <p className="mt-4 text-sm text-text-muted">
        第一版请从具体知识库进入论文列表。全局论文检索将在论文详情和筛选 API 完成后接入。
      </p>
      <Link href="/knowledge-bases" className="mt-6 inline-block rounded-md bg-brand px-5 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-hover">
        前往我的研究库
      </Link>
    </div>
  );
}