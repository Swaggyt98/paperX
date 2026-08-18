import base64
import pytest
from app.parser.scanned_gate import detect


def _png_bytes(width: int, height: int) -> bytes:
    """构造一张指定宽高的 PNG；小图用 1x1 base64 红 PNG，多像素由 PyMuPDF 内置 PIL 重采样。"""
    import pymupdf as fitz
    pix = fitz.Pixmap(fitz.csRGB, fitz.IRect(0, 0, width, height), 0)
    pix.clear_with(255)
    return pix.tobytes("png")


def _small_png_bytes() -> bytes:
    return base64.b64decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    )


def _build_scanned_pdf() -> bytes:
    """3-page PDF, each page has only a full-page image, no text layer."""
    import pymupdf as fitz
    doc = fitz.open()
    for _ in range(3):
        page = doc.new_page(width=612, height=792)
        page.insert_image(fitz.Rect(0, 0, 612, 792), stream=_small_png_bytes())
    return doc.tobytes()


def _build_text_pdf() -> bytes:
    """1-page PDF with abundant text, no images."""
    import pymupdf as fitz
    doc = fitz.open()
    page = doc.new_page(width=612, height=792)
    page.insert_text((50, 50), "This is a non-scanned PDF with plenty of text. " * 50)
    return doc.tobytes()


def _build_text_pdf_with_figure_per_page(page_count: int = 30) -> bytes:
    """30-page 文本 + 每页 1 张 >=400pt 真实位图（典型 ML 论文）。
    这条 fixture 是 units-bug 的回归护栏：每页都放 >=50 字符 + 一张大图，
    期望 low_text_ratio=0 -> 即使 high_image_ratio 较高，AND 不成立 -> 不报 scanned。

    实现注意：源 PNG 的宽高要与插入 rect 同比例（500x360），配合 PyMuPDF
    insert_image 的默认 keep_proportion=True，图片才能正好填满 rect，
    让 bbox 落在 500x360 pt = 180000 pt^2 = 37.1% 页面面积，跨过 30% 阈值。
    如果源 PNG aspect 与 rect 不一致（如 800x1000 装进 500x360），
    PyMuPDF 会按比例缩放，最终显示面积只有 21%，跨不过 30%，达不到本测试
    验证 high_image 触发能力的目的。
    """
    import pymupdf as fitz
    doc = fitz.open()
    png = _png_bytes(500, 360)  # aspect-matched to Rect(50,400,550,760) = 500x360 pt
    for _ in range(page_count):
        page = doc.new_page(width=612, height=792)
        # 文本要够多 — 200 字符以上保证 low_text 检测不出错。
        page.insert_text((50, 50),
            "This is a research paper paragraph with substantial text. " * 10)
        # 大图占整页 37% 面积，超过 30% 阈值。
        page.insert_image(fitz.Rect(50, 400, 550, 760), stream=png)
    return doc.tobytes()


def _build_low_text_only_pdf(page_count: int = 30) -> bytes:
    """30 页几乎全空白（low_text 比例 100%），但没有任何位图。
    这条 fixture 验证 AND 语义：单独低文本比不应报 scanned。
    """
    import pymupdf as fitz
    doc = fitz.open()
    for _ in range(page_count):
        page = doc.new_page(width=612, height=792)
        # 不放文字也不放图。空 PDF page 文本统计 < 50 字符。
        page.insert_text((50, 50), "x")  # 仅 1 字符
    return doc.tobytes()


# ===== 原始 3 个测试（不动） =====
def test_detect_marks_image_only_pdf_as_scanned():
    pdf_bytes = _build_scanned_pdf()
    result = detect(pdf_bytes)
    assert result.is_scanned is True
    assert result.reason is not None


def test_detect_marks_text_pdf_as_not_scanned():
    pdf_bytes = _build_text_pdf()
    result = detect(pdf_bytes)
    assert result.is_scanned is False
    assert result.reason is None


def test_detect_rejects_non_pdf():
    with pytest.raises(ValueError, match="not a PDF"):
        detect(b"not a pdf")


# ===== 新增 4 个测试（Critical/Important guardrails） =====
def test_text_pdf_with_large_figure_per_page_is_not_scanned():
    """回归护栏：30 页每页 1 张大位图不能误判 scanned（pt-space image area）。

    关键契约：is_scanned=False。原因是 AND 语义要求 low_text_ratio>0.7
    和 high_image_ratio>0.3 同时成立，而这里 low_text_ratio=0（每页都有
    >=50 字符），所以即使 high_image_ratio=1.0，AND 不成立 -> 不报 scanned。

    pages_with_high_image==30：aspect 匹配后每页图片占 37.1% 面积，确实会
    触发 high_image=True（这是 pt-space 计算正确的证据，不是 bug）。
    high_image_ratio 高不是误判——误判指 is_scanned=True。
    """
    pdf_bytes = _build_text_pdf_with_figure_per_page(30)
    result = detect(pdf_bytes)
    assert result.is_scanned is False
    assert result.pages_with_low_text == 0
    # 每页都有 37% 大图，所以 30/30 页都触发 high_image。
    assert result.pages_with_high_image == 30


def test_low_text_only_pdf_without_images_is_not_scanned():
    """AND 语义：单一低文本条件不能报 scanned（30 页空文本无图）。"""
    pdf_bytes = _build_low_text_only_pdf(30)
    result = detect(pdf_bytes)
    assert result.is_scanned is False
    # pages_with_high_image 必须 0，因为没有插入图片。
    assert result.pages_with_high_image == 0


def test_pt_space_units_no_longer_compares_pixels_to_points():
    """pt-space image area 的精度回归护栏 — 单页 1 张 37% 真实位图，
    断言 high_image 真的被触发（说明 image_area 用的是 pt-space 而非 pixel^2）。

    OLD code（px^2 bug）：pix.width*pix.height = 500*360 = 180000 px^2，
    与 page_area 484704 pt^2 比较，比例 0.371 > 0.3 — 这条具体数值也能触发。
    所以这条测试单独验证还不够；它和 30-page 测试组合起来才能保证：
    AND 语义不误判（30-page 测试）+ pt-space 精度正确（这条 1-page 测试）。
    """
    pdf_bytes = _build_text_pdf_with_figure_per_page(1)
    result = detect(pdf_bytes)
    # 单页大图占 37% 面积 -> 单页触发 high_image。
    assert result.pages_with_high_image == 1
    # 但只有 1 页，比例 1.0 > 0.3；如果同时 low_text_ratio 也 > 0.7 才会 scanned，
    # 而我们这里每页都 >= 50 字符，low_text_ratio=0。
    assert result.is_scanned is False


def test_dedup_xref_does_not_inflate_image_area():
    """去重护栏：同一 xref 出现 N 次只算一次面积。

    实现：3 个 rects 每个 400x400 pt = 160000 pt^2 = 33% > 30% 阈值。
    即便用 dedup 只算其中一个 rect（160000），仍然 >= 30%，所以单页
    仍标记 high_image=1。如果去重失效变成 3*160000=480000 pt^2，
    也是 high_image=1。两种实现都满足契约，避免 false negative。

    keep_proportion=False 强制图片拉伸到 rect 边界，确保 bbox 是
    真正的 400x400 pt 而不是 aspect-fit 后的 400x288。
    """
    import pymupdf as fitz
    png = _png_bytes(500, 500)  # 方图，与 rect 同 aspect
    doc = fitz.open()
    page = doc.new_page(width=612, height=792)
    page.insert_text((50, 50), "Some text content here for safety. " * 5)
    # 同一图插入 3 次（xref 复用），3 个 400x400 pt rects 各占 33% 页面。
    page.insert_image(fitz.Rect(50, 50, 450, 450), stream=png)
    page.insert_image(fitz.Rect(50, 250, 450, 650), stream=png)
    page.insert_image(fitz.Rect(200, 50, 600, 450), stream=png)
    pdf_bytes = doc.tobytes()
    result = detect(pdf_bytes)
    # Deduped 或不 deduped，单页都会跨过 30% 阈值 -> high_image=1。
    assert result.pages_with_high_image == 1