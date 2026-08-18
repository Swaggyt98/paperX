"""Docling 模型权重预下载脚本（CI / 离线部署用）。

默认缓存目录为 `/paperx-ai-models`，可通过环境变量 `PAPERX_MODEL_CACHE` 覆盖。
权重模型来自 huggingface `ds4sd/docling-models`，约 500 MB。
"""
import os
import sys


def main() -> int:
    cache_dir = os.environ.get("PAPERX_MODEL_CACHE", "/paperx-ai-models")
    target = os.path.join(cache_dir, "docling")
    try:
        from huggingface_hub import snapshot_download
    except ImportError:
        print(
            "huggingface_hub missing; install via `pip install huggingface_hub`",
            file=sys.stderr,
        )
        return 1
    os.makedirs(target, exist_ok=True)
    snapshot_download(
        repo_id="ds4sd/docling-models",
        cache_dir=target,
    )
    print(f"Docling models cached at {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main())