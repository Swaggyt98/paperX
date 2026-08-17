"use client";

const SCALE_STEPS = [0.5, 0.75, 1, 1.25, 1.5, 2] as const;

export type PdfToolbarProps = {
  currentPage: number;
  pageCount: number;
  scale: number;
  onScaleChange(scale: number): void;
  onFitWidth(): void;
  onRotate(delta: -90 | 90): void;
};

export function PdfToolbar({
  currentPage,
  pageCount,
  scale,
  onScaleChange,
  onFitWidth,
  onRotate,
}: PdfToolbarProps) {
  const lowerScale = [...SCALE_STEPS].reverse().find((step) => step < scale);
  const higherScale = SCALE_STEPS.find((step) => step > scale);

  return (
    <div className="pdf-toolbar" role="toolbar" aria-label="PDF 阅读工具">
      <span className="pdf-toolbar-pages" aria-live="polite">第 {currentPage} 页 / {pageCount} 页</span>
      <span className="pdf-toolbar-divider" aria-hidden="true" />
      <button type="button" aria-label="缩小" disabled={lowerScale === undefined} onClick={() => lowerScale !== undefined && onScaleChange(lowerScale)}>
        −
      </button>
      <span className="pdf-toolbar-scale">{Math.round(scale * 100)}%</span>
      <button type="button" aria-label="放大" disabled={higherScale === undefined} onClick={() => higherScale !== undefined && onScaleChange(higherScale)}>
        +
      </button>
      <button type="button" aria-label="适合宽度" onClick={onFitWidth}>适合宽度</button>
      <span className="pdf-toolbar-divider" aria-hidden="true" />
      <button type="button" aria-label="逆时针旋转" onClick={() => onRotate(-90)}>↶</button>
      <button type="button" aria-label="顺时针旋转" onClick={() => onRotate(90)}>↷</button>
    </div>
  );
}
