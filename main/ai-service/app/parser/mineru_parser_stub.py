"""MinerUParser 接口占位：未来顶配解析器升级入口。

实际 MinerU provider 不在本 spec 范围内（spec §13.3）；本 stub 仅保留接口位置
以满足后续 refactor 时不改 ParserProvider 协议（spec §7.1 边缘）。
"""
from app.parser.models import DocumentParseResult


class MinerUParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        raise NotImplementedError(
            "MinerU is a future top-tier upgrade entry; "
            "see docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md section 13.3"
        )
