#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""一次性历史日志脱敏：处理启用落盘脱敏之前产生的日志。

- 只改 backend/logs 下的 .json/.jsonl，规则与后端 SensitiveDataMasker 一致；
- 原文件备份到系统临时目录（不进入仓库），并记录脱敏前后的 SHA-256 与命中数；
- 结果写入 results/log_remediation.json。
"""
import hashlib
import json
import os
import re
import shutil
import tempfile
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOGS = ROOT / "backend" / "logs"
OUT = ROOT / "experiments" / "exp10" / "results" / "log_remediation.json"

RULES = [
    ("idCard", re.compile(r"(?<!\d)(\d{6})(\d{8})(\d{3}[0-9Xx])(?!\d)"),
     lambda m: m.group(1) + "********" + m.group(3)),
    ("bankCard", re.compile(r"(?<!\d)(\d{4})(\d{8,11})(\d{4})(?!\d)"),
     lambda m: m.group(1) + "****" + m.group(3)),
    ("phone", re.compile(r"(?<!\d)(1[3-9]\d)(\d{4})(\d{4})(?!\d)"),
     lambda m: m.group(1) + "****" + m.group(3)),
    ("email", re.compile(r"([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*(@[A-Za-z0-9.-]+\.[A-Za-z]{2,})"),
     lambda m: m.group(1) + "***" + m.group(2)),
    ("apiKey", re.compile(r"(?i)(sk-)([A-Za-z0-9]{8,})"),
     lambda m: m.group(1) + "****" + m.group(2)[-4:]),
    ("bearer", re.compile(r"(?i)(bearer\s+)([A-Za-z0-9._-]{8,})"),
     lambda m: m.group(1) + "****"),
]


def mask(text):
    count = 0
    for _, pattern, replacement in RULES:
        def sub(match):
            nonlocal count
            count += 1
            return replacement(match)
        text = pattern.sub(sub, text)
    return text, count


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()[:16]


def main():
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    backup = Path(tempfile.gettempdir()) / f"exp10-log-backup-{stamp}"
    backup.mkdir(parents=True, exist_ok=True)
    files = []
    total_before = total_after = 0
    for path in sorted(LOGS.rglob("*")):
        if not path.is_file() or path.suffix not in {".json", ".jsonl"}:
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        masked, count = mask(text)
        if count == 0:
            continue
        target = backup / path.relative_to(LOGS)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)
        path.write_text(masked, encoding="utf-8")
        _, remaining = mask(masked)
        after = remaining
        total_before += count
        total_after += after
        files.append({
            "file": str(path.relative_to(ROOT)).replace("\\", "/"),
            "masked": count,
            "remaining": after,
            "shaBefore": sha(text),
            "shaAfter": sha(masked),
        })
    report = {
        "generatedAt": datetime.now().isoformat(timespec="seconds"),
        "backupDir": "<系统临时目录>/" + backup.name,
        "filesChanged": len(files),
        "maskedTotal": total_before,
        "remainingTotal": total_after,
        "files": files,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"处理文件 {len(files)} 个，掩码 {total_before} 处，剩余 {total_after} 处；备份 {backup}")


if __name__ == "__main__":
    main()
