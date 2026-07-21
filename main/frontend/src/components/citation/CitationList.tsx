import { CitationCard } from "@/components/citation/CitationCard";
import type { QaCitation } from "@/types";

export function CitationList({ citations }: { citations: QaCitation[] }) {
  if (citations.length === 0) return null;

  return (
    <section className="citation-list" aria-label="引用来源">
      <h3>引用来源</h3>
      {citations.map((citation) => <CitationCard citation={citation} key={citation.citationId} />)}
    </section>
  );
}
