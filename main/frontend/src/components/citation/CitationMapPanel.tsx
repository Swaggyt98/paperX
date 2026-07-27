const PAGE_WIDTH_PT = 612;
const PAGE_HEIGHT_PT = 792;
const FRAME_WIDTH_PX = 200;
const FRAME_HEIGHT_PX = 260;

type CitationMapItem = {
  paperTitle: string;
  pageNo: number;
  bbox: number[] | null;
};

type CitationMapPanelProps = {
  citations: CitationMapItem[];
};

export function CitationMapPanel({ citations }: CitationMapPanelProps) {
  if (citations.length === 0) {
    return <p data-testid="citation-map-empty">无引用可视化</p>;
  }
  return (
    <section data-testid="citation-map" aria-label="引用位置可视化" className="citation-map-panel">
      {citations.map((citation, index) => {
        if (!citation.bbox || citation.bbox.length !== 4) {
          return (
            <p key={index} data-testid="citation-map-no-bbox" className="citation-map-empty">
              {citation.paperTitle} 第 {citation.pageNo} 页暂无 bbox
            </p>
          );
        }
        const [x0, y0, x1, y1] = citation.bbox;
        const scaleX = FRAME_WIDTH_PX / PAGE_WIDTH_PT;
        const scaleY = FRAME_HEIGHT_PX / PAGE_HEIGHT_PT;
        const left = x0 * scaleX;
        const top = (PAGE_HEIGHT_PT - y1) * scaleY;
        const width = (x1 - x0) * scaleX;
        const height = (y1 - y0) * scaleY;
        return (
          <figure
            key={index}
            data-testid={`citation-map-frame-${index}`}
            data-citation-index={index}
            className="citation-map-frame"
            style={{ width: `${FRAME_WIDTH_PX}px`, height: `${FRAME_HEIGHT_PX}px` }}
          >
            <div
              data-testid={`citation-map-rect-${index}`}
              className="citation-map-rect"
              style={{
                position: "absolute",
                left: `${left}px`,
                top: `${top}px`,
                width: `${width}px`,
                height: `${height}px`,
              }}
            />
            <figcaption className="citation-map-caption">
              {citation.paperTitle} 第 {citation.pageNo} 页 [{x0}, {y0}, {x1}, {y1}]
            </figcaption>
          </figure>
        );
      })}
    </section>
  );
}