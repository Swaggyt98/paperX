import { LoginForm } from "@/components/auth/LoginForm";

export default function LoginPage() {
  return (
    <main className="login-page">
      <section className="login-copy">
        <p className="eyebrow">PaperX 研究助手</p>
        <h1>进入你的研究工作台</h1>
        <p>管理论文、跟踪解析状态，并为后续证据问答准备知识库。</p>
      </section>
      <section className="panel login-panel" aria-label="登录表单">
        <LoginForm />
      </section>
    </main>
  );
}

