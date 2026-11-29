#!/usr/bin/env python3
"""Build dist/学号_姓名.zip and dist/清单.txt.

Usage (from repository root):
    python dist/pack.py

Included: src/, db/, docs/report/报告.md, docs/uml/out/, pom.xml, README.md
Excluded: target/, .git/, logs/, storage/, .tools/, .m2repo/, dist/ itself,
          docs drafts, build caches and editor temp files.
"""
from __future__ import annotations

import hashlib
import os
import sys
import zipfile
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DIST = ROOT / "dist"
ZIP_NAME = "学号_姓名.zip"
MANIFEST_NAME = "清单.txt"

INCLUDE_DIRS = [
    "src",
    "db",
    "docs/uml/out",
    "tools",
]
INCLUDE_FILES = [
    "pom.xml",
    "README.md",
    "docs/report/报告.md",
]

EXCLUDE_DIR_NAMES = {
    "target", ".git", "logs", "storage", ".tools", ".m2repo", "dist",
    "__pycache__", ".idea", ".vscode", "node_modules",
}
EXCLUDE_FILE_SUFFIXES = (".pyc", ".pyo", ".log", ".tmp", ".swp", ".bak")
EXCLUDE_FILE_NAMES = {".DS_Store", "Thumbs.db", "desktop.ini"}


def keep(path: Path) -> bool:
    if path.name in EXCLUDE_FILE_NAMES:
        return False
    if path.name.startswith("~$"):
        return False
    if path.suffix.lower() in EXCLUDE_FILE_SUFFIXES:
        return False
    return True


def collect() -> list[Path]:
    files: list[Path] = []
    for rel in INCLUDE_FILES:
        p = ROOT / rel
        if not p.is_file():
            sys.exit(f"missing required file: {rel}")
        files.append(p)
    for rel in INCLUDE_DIRS:
        base = ROOT / rel
        if not base.is_dir():
            sys.exit(f"missing required dir: {rel}")
        for dirpath, dirnames, filenames in os.walk(base):
            dirnames[:] = sorted(
                d
                for d in dirnames
                if d not in {"__pycache__", ".git", ".idea", ".vscode", "node_modules"}
                and not (
                    Path(dirpath) == ROOT
                    and d in {"target", "logs", "storage", ".tools", ".m2repo", "dist"}
                )
            )
            for name in sorted(filenames):
                p = Path(dirpath) / name
                if keep(p):
                    files.append(p)
    return sorted(set(files), key=lambda p: p.relative_to(ROOT).as_posix())


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    files = collect()
    DIST.mkdir(exist_ok=True)
    zip_path = DIST / ZIP_NAME
    rows = []
    total = 0
    for p in files:
        data = p.read_bytes()
        rel = p.relative_to(ROOT).as_posix()
        rows.append((sha256(data), rel, len(data)))
        total += len(data)

    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for p in files:
            zf.write(p, p.relative_to(ROOT).as_posix())

    now = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    lines = [
        "安全文件管理系统 · 交付包清单",
        f"生成时间：{now}",
        f"生成命令：python dist/pack.py",
        f"压缩包：dist/{ZIP_NAME}",
        f"文件数：{len(rows)}",
        f"解压后总字节：{total}",
        "",
        "sha256                                                           size  相对路径",
    ]
    for digest, rel, size in rows:
        lines.append(f"{digest}  {size:>8}  {rel}")
    (DIST / MANIFEST_NAME).write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")

    print(f"wrote {zip_path} ({len(rows)} files, {total} bytes)")
    print(f"wrote {DIST / MANIFEST_NAME}")


if __name__ == "__main__":
    main()
