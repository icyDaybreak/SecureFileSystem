#!/usr/bin/env python
"""Markdown house style: check or fix the mechanical formatting of every doc.

Rules (content is never rewritten, only its white-space/structure):
  R1  UTF-8 without BOM; LF line endings; exactly one trailing newline.
  R2  No trailing white-space; tabs expanded to 4 spaces (outside code fences).
  R3  At most one blank line in a row (outside code fences, where output is kept).
  R4  Blank line around headings and fenced code blocks.
  R5  Every opening code fence carries a language tag (inferred when missing).
  R6  Table delimiter rows have exactly as many cells as the header row.

Usage:
    python tools/docstyle.py --check [paths...]   # report only, exit 1 on drift
    python tools/docstyle.py --fix   [paths...]   # rewrite files in place
Default paths: every *.md tracked by git, plus 01/02/03 at the repository root.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FENCE = "```"


def md_files() -> list[Path]:
    out = subprocess.run(
        ["git", "-c", "core.quotepath=false", "ls-files", "*.md"],
        cwd=ROOT, capture_output=True, text=True, encoding="utf-8",
    ).stdout.splitlines()
    files = [ROOT / line for line in out if line]
    return sorted(files)


def infer_language(block: list[str]) -> str:
    head = "\n".join(block[:3])
    text = "\n".join(block)
    if re.search(r"HTTP/1\.1|^>\s*(GET|POST|PUT|DELETE)\s", head, re.M):
        return "http"
    if re.search(r"curl |^git |^mvn |^java -jar|^bash |^#!/", head, re.M):
        return "bash"
    if re.search(r"PS>|PS C:|Get-[A-Z]|Import-Module|^\$env:", head, re.M):
        return "powershell"
    if re.search(r"(@Test|public class|private [A-Z]|import java\.|static void )", text):
        return "java"
    if re.search(r"\b(SELECT|INSERT|UPDATE|DELETE|CREATE TABLE|ALTER TABLE)\b", head, re.I) \
            or "mysql " in head:
        return "sql"
    stripped = head.lstrip()
    if stripped.startswith("{") or stripped.startswith("["):
        return "json"
    if stripped.startswith("<"):
        return "xml"
    if re.search(r"^[A-Za-z0-9_.-]+:\s*$", head, re.M) and re.search(r"^\s{2}\S", head, re.M):
        return "yaml"
    return "text"


def normalize(text: str) -> tuple[str, list[str]]:
    issues: list[str] = []
    lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    if lines and lines[-1] == "":
        lines = lines[:-1]

    out: list[str] = []
    in_fence = False
    fence_lang_missing = False
    fence_index = -1
    open_indent = ""
    block: list[str] = []
    pending_blank = False

    def push(line: str) -> None:
        out.append(line)

    def ensure_blank() -> None:
        if out and out[-1].strip() != "":
            out.append("")

    for line in lines:
        if line.lstrip().startswith(FENCE):
            indent = line[: len(line) - len(line.lstrip())]
            if not in_fence:
                stripped = line.strip()
                lang = stripped[3:].strip()
                if not lang:
                    fence_lang_missing = True
                    lang = "TEXT-PENDING"
                ensure_blank()
                in_fence = True
                block = []
                push(f"{indent}{FENCE}{lang}")
                fence_index = len(out) - 1
                open_indent = indent
            else:
                in_fence = False
                if fence_lang_missing:
                    out[fence_index] = f"{open_indent}{FENCE}{infer_language(block)}"
                    fence_lang_missing = False
                push(f"{indent}{FENCE}")
                pending_blank = True
                issues.append("fence language")
            continue

        if in_fence:
            block.append(line)
            push(line)
            continue

        line = line.rstrip(" \t")
        if "\t" in line:
            line = line.expandtabs(4)
            issues.append("tab")
        if line == "":
            pending_blank = False
            if out and out[-1] == "":
                issues.append("blank run")
                continue
            push(line)
            continue
        if line.startswith("#"):
            ensure_blank()
            push(line)
            pending_blank = True
            continue
        if pending_blank:
            ensure_blank()
            pending_blank = False
        push(line)

    # collapse a trailing blank line added after the last heading
    while len(out) > 1 and out[-1] == "" and out[-2] == "":
        out.pop()

    # table delimiter rows must match the header width
    fixed: list[str] = []
    for index, line in enumerate(out):
        cells = line.strip()
        is_delim = bool(re.fullmatch(r"\|[\s:|-]+\|", cells)) and "-" in cells
        if is_delim and fixed:
            previous = fixed[-1].strip()
            if previous.startswith("|") and previous.endswith("|"):
                header_cells = len(previous.strip("|").split("|"))
                delim_cells = len(cells.strip("|").split("|"))
                if header_cells != delim_cells:
                    fixed.append("|" + "|".join([" --- "] * header_cells) + "|")
                    issues.append("table delimiter width")
                    continue
        fixed.append(line)

    text_out = "\n".join(fixed).rstrip("\n") + "\n"
    if text_out != text:
        issues.append("changed")
    return text_out, issues


def display(path: Path) -> str:
    try:
        return str(path.relative_to(ROOT)).replace("\\", "/")
    except ValueError:
        return str(path)


def main(argv: list[str]) -> int:
    mode = "--check"
    args = [item for item in argv[1:] if not item.startswith("--")]
    if "--fix" in argv:
        mode = "--fix"
    files = md_files()
    if args:
        wanted = {arg.replace("\\", "/").lower() for arg in args}
        files = [f for f in files if any(display(f).lower().endswith(w) for w in wanted)]
    drift = 0
    for path in files:
        raw = path.read_bytes()
        text = raw.decode("utf-8-sig")
        new, issues = normalize(text)
        if new == text and raw.startswith(b"\xef\xbb\xbf") is False:
            continue
        if raw.startswith(b"\xef\xbb\xbf"):
            issues.append("bom")
        if issues:
            drift += 1
            print(f"{mode.upper():5s} {display(path):56s} {', '.join(sorted(set(issues)))}")
            if mode == "--fix":
                path.write_text(new, encoding="utf-8", newline="\n")
    print(f"\n{len(files)} files, {drift} with drift")
    return 1 if (mode == "--check" and drift) else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
