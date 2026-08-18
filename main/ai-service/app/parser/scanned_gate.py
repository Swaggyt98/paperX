"""扫描版前置门：用 PyMuPDF 文本密度 + 图像占比判断是否扫描版。

阈值（spec §8.2）：
  - 当且仅当 (a) 文本密度 < 50 字符的页占总页 > 70%
              AND (b) 任一页 image_area_ratio > 0.3
              同时满足时，判定为扫描版。
也就是说 OR 不再被允许——单一条件触发会引入假阳性（图多的合法文稿）。
"""
import logging
from dataclasses import dataclass

import pymupdf as fitz

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class DetectionResult:
    is_scanned: bool
    reason: str | None
    pages_with_low_text: int
    pages_with_high_image: int


def detect(content: bytes) -> DetectionResult:
    if not content.startswith(b"%PDF"):
        raise ValueError("input is not a PDF")
    with fitz.open(stream=content, filetype="pdf") as doc:
        total_pages = max(1, doc.page_count)
        low_text_pages = 0
        high_image_pages = 0
        for page in doc:
            text = (page.get_text("text") or "").strip()
            if len(text) < 50:
                low_text_pages += 1
            page_area = max(1.0, page.rect.width * page.rect.height)
            image_area = 0.0
            # 用 page.get_image_info 拿 image bbox（已经是 PDF pt 单位），
            # 避免 Pixmap.width*height 这种 pixel 单位混入。
            seen = set()
            for info in page.get_image_info(xrefs=True):
                xref = info.get("xref")
                if xref is None or xref in seen:
                    continue
                seen.add(xref)
                bbox = info.get("bbox")
                if bbox is None:
                    continue
                try:
                    w = float(bbox[2] - bbox[0])
                    h = float(bbox[3] - bbox[1])
                except Exception as e:
                    logger.debug("image_area: skip bbox %s: %s", bbox, e)
                    continue
                image_area += max(0.0, w) * max(0.0, h)
            if image_area > 0.30 * page_area:
                high_image_pages += 1
    low_text_ratio = low_text_pages / total_pages
    high_image_ratio = high_image_pages / total_pages
    # AND per spec §8.2: 两条阈值同时达到才报 scanned。
    if low_text_ratio > 0.7 and high_image_ratio > 0.3:
        reasons = ["low_text_density", "high_image_ratio"]
        return DetectionResult(
            is_scanned=True,
            reason=";".join(reasons),
            pages_with_low_text=low_text_pages,
            pages_with_high_image=high_image_pages,
        )
    return DetectionResult(
        is_scanned=False,
        reason=None,
        pages_with_low_text=low_text_pages,
        pages_with_high_image=high_image_pages,
    )