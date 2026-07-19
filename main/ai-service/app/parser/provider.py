from io import BytesIO
import shutil
import subprocess
import tempfile
from pathlib import Path
from typing import Protocol

from app.parser.models import DocumentParseResult, ParsedPage


class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult:
        """Parse PDF bytes into a normalized document result."""


class FallbackPdfParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        pages = self._parse_with_pypdf(content)
        if pages is None:
            pages = self._parse_with_pdftotext(content)

        paragraph_count = sum(_count_paragraphs(page.text) for page in pages)
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=paragraph_count,
            pages=pages,
            parse_quality="OK" if paragraph_count > 0 else "LOW",
        )

    def _parse_with_pypdf(self, content: bytes) -> list[ParsedPage] | None:
        try:
            from pypdf import PdfReader
        except ModuleNotFoundError:
            return None

        reader = PdfReader(BytesIO(content))
        return [
            ParsedPage(page_no=index + 1, text=_normalize_text(page.extract_text() or ""))
            for index, page in enumerate(reader.pages)
        ]

    def _parse_with_pdftotext(self, content: bytes) -> list[ParsedPage]:
        if shutil.which("pdftotext") is None:
            raise RuntimeError("no PDF fallback parser is available")

        with tempfile.TemporaryDirectory() as temp_dir:
            pdf_path = Path(temp_dir) / "input.pdf"
            text_path = Path(temp_dir) / "output.txt"
            pdf_path.write_bytes(content)
            subprocess.run(
                ["pdftotext", "-layout", str(pdf_path), str(text_path)],
                check=True,
                capture_output=True,
            )
            raw_pages = text_path.read_text(encoding="utf-8", errors="replace").split("\f")

        pages = [
            ParsedPage(page_no=index + 1, text=_normalize_text(text))
            for index, text in enumerate(raw_pages)
            if text.strip()
        ]
        return pages or [ParsedPage(page_no=1, text="")]


def _normalize_text(text: str) -> str:
    return "\n".join(line.rstrip() for line in text.strip().splitlines())


def _count_paragraphs(text: str) -> int:
    return sum(1 for block in text.split("\n\n") if block.strip())
