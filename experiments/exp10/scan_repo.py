#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""实验10 依赖与密钥核查。

输出 results/security_scan.json：
- 工作树（git 跟踪文件）中的密钥特征命中；
- Git 历史提交中的密钥特征命中；
- .env.local 忽略状态与跟踪状态；
- 后端/前端依赖清单；
- 运行配置核对（监听地址、DDL、日志级别、CORS）。
"""
import json
import re
import subprocess
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESULTS = ROOT / "experiments" / "exp10" / "results"
OUT = RESULTS / "security_scan.json"

SECRET_PATTERNS = [
    ("qwen-key", re.compile(r"sk-[A-Za-z0-9]{24,}")),
    ("dashscope-assignment", re.compile(r"DASHSCOPE_API_KEY\s*=\s*[A-Za-z0-9]{20,}")),
    ("private-key", re.compile(r"-----BEGIN (RSA|OPENSSH|EC|PRIVATE) KEY-----")),
    ("bearer-literal", re.compile(r"Bearer\s+[A-Za-z0-9._\-]{30,}")),
]

SKIP_SUFFIX = {".png", ".jpg", ".jpeg", ".gif", ".webp", ".pdf", ".docx", ".xlsx", ".pptx",
               ".zip", ".jar", ".class", ".ico", ".woff", ".woff2", ".ttf", ".mp4", ".db"}
SKIP_DIRS = {"node_modules", "target", "dist", ".git", "logs", "data", ".chrome-profile",
             "测试", "docx_render_check", "drawio-mcp", "drawio-mcp-bundle"}


def git(*args, check=False):
    result = subprocess.run(["git", *args], cwd=str(ROOT), capture_output=True, text=True)
    if check and result.returncode != 0:
        raise RuntimeError(result.stderr.strip())
    return result.stdout


def tracked_files():
    files = []
    for line in git("ls-files").splitlines():
        path = ROOT / line
        if any(part in SKIP_DIRS for part in path.parts):
            continue
        if path.suffix.lower() in SKIP_SUFFIX:
            continue
        if path.is_file():
            files.append(path)
    return files


def scan_working_tree(files):
    hits = []
    for path in files:
        try:
            text = path.read_text(encoding="utf-8", errors="ignore")
        except Exception:  # noqa: BLE001
            continue
        for name, pattern in SECRET_PATTERNS:
            for match in pattern.finditer(text):
                line = text.count("\n", 0, match.start()) + 1
                snippet = match.group(0)
                hits.append({
                    "file": str(path.relative_to(ROOT)).replace("\\", "/"),
                    "line": line,
                    "pattern": name,
                    "preview": snippet[:6] + "…" if name != "private-key" else "PRIVATE KEY",
                })
    return hits


def scan_build():
    hits = []
    dist = ROOT / "frontend" / "dist"
    if not dist.exists():
        return hits
    for path in dist.rglob("*"):
        if not path.is_file() or path.suffix not in {".js", ".css", ".html"}:
            continue
        try:
            text = path.read_text(encoding="utf-8", errors="ignore")
        except Exception:  # noqa: BLE001
            continue
        for name, pattern in SECRET_PATTERNS:
            for match in pattern.finditer(text):
                hits.append({"file": str(path.relative_to(ROOT)).replace("\\", "/"),
                             "pattern": name, "preview": match.group(0)[:6] + "…"})
    return hits


def scan_history():
    hits = []
    commits = git("rev-list", "--all").splitlines()
    for sha in commits[:120]:
        output = git("grep", "-I", "-n", "-E", "sk-[A-Za-z0-9]{24,}|-----BEGIN (RSA|OPENSSH|EC|PRIVATE) KEY-----", sha, "--", ".")
        for line in output.splitlines():
            parts = line.split(":", 3)
            if len(parts) >= 4:
                hits.append({"commit": sha[:10], "file": parts[1], "line": parts[2], "pattern": "history-secret"})
            if len(hits) >= 20:
                return hits
    return hits


def gitignore_status():
    env = ROOT / "backend" / ".env.local"
    tracked = git("ls-files", "--error-unmatch", "backend/.env.local")
    ignored = subprocess.run(["git", "check-ignore", "-q", "backend/.env.local"], cwd=str(ROOT)).returncode == 0
    return {
        "envFileExists": env.exists(),
        "tracked": bool(tracked.strip()),
        "ignored": ignored,
    }


def dependencies():
    rows = []
    pom = (ROOT / "backend" / "pom.xml").read_text(encoding="utf-8")
    for match in re.finditer(r"<dependency>\s*<groupId>([^<]+)</groupId>\s*<artifactId>([^<]+)</artifactId>(?:\s*<version>([^<]+)</version>)?", pom):
        rows.append({"ecosystem": "maven", "name": match.group(1) + ":" + match.group(2),
                     "version": match.group(3) or "managed-by-spring-boot-3.3.5"})
    package = json.loads((ROOT / "frontend" / "package.json").read_text(encoding="utf-8"))
    for name, version in sorted(package.get("dependencies", {}).items()):
        rows.append({"ecosystem": "npm", "name": name, "version": version})
    for name, version in sorted(package.get("devDependencies", {}).items()):
        rows.append({"ecosystem": "npm-dev", "name": name, "version": version})
    return rows


def config_review():
    yml = (ROOT / "backend" / "src" / "main" / "resources" / "application.yml").read_text(encoding="utf-8")
    cors = (ROOT / "backend" / "src" / "main" / "java" / "com" / "example" / "ambiguity" / "config" / "CorsConfig.java").read_text(encoding="utf-8")
    return {
        "serverAddress": re.search(r"address:\s*\$\{SERVER_ADDRESS:([^}]+)\}", yml).group(1) if re.search(r"address:\s*\$\{SERVER_ADDRESS:([^}]+)\}", yml) else "未配置",
        "ddlAuto": re.search(r"ddl-auto:\s*(\S+)", yml).group(1) if re.search(r"ddl-auto:\s*(\S+)", yml) else "未配置",
        "actuator": "actuator" in yml,
        "corsOrigins": re.findall(r'"http://[^"]+"', cors),
        "debug": bool(re.search(r"^\s*debug:\s*true", yml, re.M)),
        "logLevel": re.findall(r"logging:\s*\n(?:\s+.*\n)*", yml) or [],
    }


def main():
    RESULTS.mkdir(parents=True, exist_ok=True)
    files = tracked_files()
    work_hits = scan_working_tree(files)
    history_hits = scan_history()
    build_hits = scan_build()
    env = gitignore_status()
    deps = dependencies()
    config = config_review()
    scan = {
        "generatedAt": datetime.now().isoformat(timespec="seconds"),
        "trackedFiles": len(files),
        "secretHits": work_hits,
        "historyHits": history_hits,
        "buildHits": build_hits,
        "envIgnored": env["ignored"] and not env["tracked"],
        "env": env,
        "dependencies": deps,
        "config": config,
        "summary": {
            "workingTreeSecretHits": len(work_hits),
            "historySecretHits": len(history_hits),
            "buildSecretHits": len(build_hits),
            "dependencyCount": len(deps),
        },
    }
    OUT.write_text(json.dumps(scan, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"跟踪文件 {len(files)}；工作树密钥命中 {len(work_hits)}；历史命中 {len(history_hits)}；"
          f".env.local 忽略={env['ignored']} 已跟踪={env['tracked']}")
    print(f"结果写入 {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
