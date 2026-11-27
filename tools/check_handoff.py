#!/usr/bin/env python3
"""Validate a 【复核包】 / 【复核回执】 block. Rules: docs/00-kickoff.md 3.3-3.8.

Single source of truth for the checker; tools/check-handoff.ps1 is a wrapper.
Exit 0 = PASS, 1 = FAIL.
"""
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent

PACKET_KEYS = ["卡号：", "commit：", "审计表：", "命令：", "变更摘要：", "风险自述：", "遗留："]
RECEIPT_KEYS = ["卡号：", "审计表：", "结论：", "签字：", "授权：", "落盘：",
                "证据：", "遗留：", "【增加可靠的测试点】", "下一步："]

SECTION_RE = re.compile(r"^(【[^】]+】|[\u4e00-\u9fffA-Za-z]+：)")


def section_items(lines, header):
    """Return non-empty lines under a header, stopping at the next header/key."""
    out, inside = [], False
    for line in lines:
        t = line.strip()
        if t == header:
            inside = True
            continue
        if inside:
            if SECTION_RE.match(t) and t != header:
                break
            if t:
                out.append(t)
    return out


def key_line(lines, key):
    for line in lines:
        t = line.strip()
        if t.startswith(key):
            return t[len(key):].strip()
    return None


def main():
    if len(sys.argv) != 2:
        print("usage: check_handoff.py <file>")
        return 2
    path = Path(sys.argv[1])
    if not path.exists():
        print(f"FAIL: file not found: {path}")
        return 1

    text = path.read_text(encoding="utf-8-sig")
    lines = text.splitlines()
    errors = []

    first = next((ln.strip() for ln in lines if ln.strip()), "")
    if first.startswith("【复核包】"):
        kind = "packet"
    elif first.startswith("【复核回执】"):
        kind = "receipt"
    else:
        print("FAIL: first line must be 【复核包】 or 【复核回执】")
        return 1

    for key in (PACKET_KEYS if kind == "packet" else RECEIPT_KEYS):
        if key not in text:
            errors.append(f"缺字段：{key}")

    card = key_line(lines, "卡号：") or ""
    if not card:
        errors.append("卡号为空")
    elif not re.match(r"^P\d+-[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$", card):
        errors.append(f"卡号格式应为 P<阶段>-<序号或短名>，实际：{card}")

    if kind == "receipt":
        conclusion = key_line(lines, "结论：") or ""
        if conclusion not in ("通过", "打回", "证据不足"):
            errors.append("结论只能是 通过 / 打回 / 证据不足")

        signer = key_line(lines, "签字：") or ""
        if not signer:
            errors.append("签字为空")
        elif re.search(r"AI|模型|助手|系统", signer):
            errors.append("签字人不得是 AI/模型/助手/系统")

        auth = key_line(lines, "授权：") or ""
        if not auth:
            errors.append("授权原话为空：必须逐字引用人工确认的话")
        elif re.search(r"AI|模型|助手|系统", auth):
            errors.append("授权不得由 AI/模型 代述")

        if not re.match(r"^[0-9a-f]{7,}", key_line(lines, "落盘：") or ""):
            errors.append("落盘必须是 7 位以上 sha")

        evidence = section_items(lines, "证据：")
        if not any("→" in ln for ln in evidence):
            errors.append("证据段必须含“命令 → 关键输出”")

        audit_rel = key_line(lines, "审计表：") or ""
        if not audit_rel:
            errors.append("审计表路径为空")
        else:
            audit_path = REPO / audit_rel
            if not audit_path.exists():
                errors.append(f"审计表不存在：{audit_rel}")
            else:
                audit_text = audit_path.read_text(encoding="utf-8-sig")
                if "☑ 通过" not in audit_text:
                    errors.append("审计表未勾选“☑ 通过”（人工可能还没签）")
                sign = next((ln for ln in audit_text.splitlines() if "签字人" in ln), "")
                if "签字人：" in sign:
                    value = sign.split("签字人：", 1)[1].strip()
                else:
                    m = re.search(r"\|\s*签字人\s*\|\s*([^|]*)\|", sign)
                    value = m.group(1).strip() if m else ""
                if not value:
                    errors.append("审计表签字人为空")
                elif re.search(r"AI|模型|助手|系统", value):
                    errors.append("审计表签字人不得是 AI/模型")

        points = section_items(lines, "【增加可靠的测试点】")
        if not points:
            errors.append("【增加可靠的测试点】为空；没有就写“无”")
        elif len(points) > 8:
            errors.append(f"增加可靠的测试点 {len(points)} 条，上限 8")

    if kind == "packet":
        summary = section_items(lines, "变更摘要：")
        if not summary:
            errors.append("变更摘要为空")
        elif len(summary) > 10:
            errors.append(f"变更摘要 {len(summary)} 行，上限 10")

    leftover = section_items(lines, "遗留：")
    if len(leftover) > 5:
        errors.append(f"遗留 {len(leftover)} 条，上限 5")

    if errors:
        print(f"FAIL: {len(errors)} problem(s)")
        for e in errors:
            print(f" - {e}")
        return 1

    print(f"PASS: {kind} validated ({path})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
