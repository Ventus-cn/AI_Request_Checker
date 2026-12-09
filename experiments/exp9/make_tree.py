# -*- coding: utf-8 -*-
import sys, io, json, html
from pathlib import Path
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')
sys.dont_write_bytecode = True

ROOT = Path(r"D:\deepseek harness workspace\AI_Request_check")
RES = ROOT / "experiments" / "exp9" / "results"

def count(p, pattern="*"):
    return len(list(p.glob(pattern))) if p.exists() else 0

rows = []
labels = [("baseline","基线 de28a89"),("round1","第一轮 5b90fd3"),("round2","第二轮 10311a7"),
          ("stability-baseline","基线重复运行"),("stability-final","最终版重复运行"),("smoke","冒烟")]
for name, label in labels:
    d = RES / name
    if not d.exists():
        continue
    raw = count(d / "raw", "*.json")
    traces = count(d / "traces", "*.jsonl")
    files = [f for f in ("results.json","summary.md","review.md") if (d / f).exists()]
    rows.append((name, label, raw, traces, files))

top = [(f.name, f.stat().st_size) for f in sorted(RES.glob("*.json"))]

def kb(n):
    return f"{n/1024:.0f} KB" if n < 1024*1024 else f"{n/1024/1024:.1f} MB"

cards = []
for name, label, raw, traces, files in rows:
    parts = []
    if raw: parts.append(f"raw {raw} 条")
    if traces: parts.append(f"traces {traces} 个")
    parts += files
    cards.append(f"""
      <div class="row">
        <div class="dir">{html.escape(name)}/</div>
        <div class="label">{html.escape(label)}</div>
        <div class="files">{html.escape(' · '.join(parts))}</div>
      </div>""")

toprows = "".join(f'<div class="row"><div class="dir">{html.escape(n)}</div><div class="label">汇总文件</div><div class="files">{kb(s)}</div></div>' for n, s in top)

doc = f"""<!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
<style>
  * {{ box-sizing: border-box; }}
  body {{ margin:0; background:#fff; color:#1b1b1b;
         font-family:"Microsoft YaHei","Segoe UI",sans-serif; }}
  .wrap {{ width:1600px; padding:38px 56px 34px; }}
  h1 {{ font-size:30px; margin:0 0 6px; font-weight:700; letter-spacing:.4px; }}
  .sub {{ font-size:15px; color:#6b6b6b; margin-bottom:22px; font-family:Consolas,monospace; }}
  .sec {{ font-size:13px; color:#8a8a8a; letter-spacing:2px; margin:16px 0 6px; text-transform:uppercase; }}
  .row {{ display:flex; align-items:baseline; padding:9px 0; border-bottom:1px solid #ededed; }}
  .dir {{ width:300px; font-family:Consolas,monospace; font-size:17px; color:#111; }}
  .dir::before {{ content:"▸ "; color:#9aa7b8; }}
  .label {{ width:230px; font-size:14px; color:#5c5c5c; }}
  .files {{ flex:1; font-size:15px; color:#333; font-family:Consolas,monospace; }}
  .note {{ margin-top:18px; font-size:13.5px; color:#7b7b7b; line-height:1.7; }}
</style></head><body><div class="wrap">
  <h1>实验9 评测结果目录</h1>
  <div class="sub">experiments/exp9/results &nbsp;·&nbsp; 实际文件统计</div>
  <div class="sec">三个版本与重复运行</div>
  {''.join(cards)}
  <div class="sec">顶层汇总</div>
  {toprows}
  <div class="note">每个版本目录下：raw/ 保存逐条 TaskView 与提交响应，results.json 保存逐条判定与汇总，
  summary.md 为同内容的表格版，traces/ 保存按 taskId 匹配的后端 JSONL 日志。</div>
</div></body></html>"""
out = ROOT / "experiments" / "exp9" / "treeview.html"
out.write_text(doc, encoding="utf-8")
print("written", out, "rows", len(rows), "top", len(top))
for r in rows: print(r)
print(top)
