export function AskEntryPanel() {
  return (
    <section className="panel">
      <h2>询问这个知识库</h2>
      <p>问答 API 接入后，可以在这里基于当前知识库提问并查看引用证据。</p>
      <button className="button button-secondary" type="button" disabled>
        问答未接入
      </button>
    </section>
  );
}
