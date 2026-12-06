# -*- coding: utf-8 -*-
"""用 Pillow 生成实验9 报告图表，避免依赖浏览器渲染。"""
from __future__ import annotations

import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(r"D:\deepseek harness workspace\AI_Request_check")
RESULTS = ROOT / "experiments" / "exp9" / "results"
SHOTS = ROOT / "实验文档" / "TEST9" / "截图"
SHOTS.mkdir(parents=True, exist_ok=True)
DATA = json.loads((RESULTS / "report_data.json").read_text(encoding="utf-8"))
FONT_PATH = "C:/Windows/Fonts/msyh.ttc"


def font(size):
    return ImageFont.truetype(FONT_PATH, size)


def canvas(w, h):
    img = Image.new("RGB", (w, h), "white")
    return img, ImageDraw.Draw(img)


def center_text(draw, xy, text, size=18, fill="#222"):
    f = font(size)
    box = draw.textbbox((0, 0), text, font=f)
    draw.text((xy[0] - (box[2] - box[0]) / 2, xy[1] - (box[3] - box[1]) / 2), text, font=f, fill=fill)


def box(draw, x, y, w, h, text, fill="#F7F9FC", stroke="#3B5B8C"):
    draw.rounded_rectangle([x, y, x + w, y + h], radius=8, fill=fill, outline=stroke, width=2)
    center_text(draw, (x + w / 2, y + h / 2), text, 18)


def arrow(draw, x1, y1, x2, y2):
    draw.line([x1, y1, x2, y2], fill="#3B5B8C", width=3)
    import math
    ang = math.atan2(y2 - y1, x2 - x1)
    for delta in (2.6, -2.6):
        draw.line([x2, y2, x2 - 12 * math.cos(ang + delta), y2 - 12 * math.sin(ang + delta)], fill="#3B5B8C", width=3)


def fig_flow():
    img, d = canvas(1360, 620)
    center_text(d, (680, 45), "实验9 评测 Harness 数据流", 28)
    nodes = [
        ("testset.json\n20 条用例", 40, 250), ("run_eval.py\n提交/轮询", 310, 250),
        ("POST /tasks\n后台执行", 580, 250), ("GET /tasks/{id}\nTaskView", 850, 250),
        ("checks.py\n固定外部检查", 1120, 250), ("人工判断\njudgments.json", 1120, 460),
        ("results/\nraw + traces", 850, 460), ("compare/aggregate\n对比与汇总", 580, 460),
    ]
    for text, x, y in nodes:
        box(d, x, y, 200, 88, text)
    arrow(d, 240, 294, 310, 294); arrow(d, 510, 294, 580, 294)
    arrow(d, 780, 294, 850, 294); arrow(d, 1050, 294, 1120, 294)
    arrow(d, 1220, 338, 1220, 460); arrow(d, 1120, 504, 1050, 504)
    arrow(d, 850, 504, 780, 504); arrow(d, 680, 460, 680, 338)
    img.save(SHOTS / "图3-1-评测流程.png")


def fig_categories():
    cats = DATA["testset"]["categories"]
    labels = {"normal": "正常", "boundary": "边界", "insufficient": "信息不足", "out_of_scope": "超范围", "invalid": "非法输入"}
    entries = list(cats.items())
    w, h = 1200, 620
    img, d = canvas(w, h)
    center_text(d, (600, 50), f"测试集类别分布（共 {DATA['testset']['total']} 条）", 26)
    maxv = max(v for _, v in entries)
    for i, (k, v) in enumerate(entries):
        y = 130 + i * 85
        d.text((160, y + 8), labels.get(k, k), font=font(20), fill="#222", anchor="ra")
        bw = max(40, int(v / maxv * 720))
        d.rounded_rectangle([190, y, 190 + bw, y + 44], radius=5, fill="#4F81BD")
        d.text((205 + bw, y + 8), f"{v} 条", font=font(20), fill="#222")
    img.save(SHOTS / "图3-2-用例分布.png")


def fig_failures():
    def stage(f):
        if "状态" in f or "没有 report" in f:
            return "模型/接口"
        if "引用" in f:
            return "引用检查"
        if "关键约束" in f:
            return "覆盖检查"
        if "冲突" in f:
            return "冲突检查"
        if "类型" in f:
            return "类型判定"
        if "AC 数量" in f or "Given" in f:
            return "结构检查"
        if "过短" in f:
            return "样例具体性"
        if "数值" in f:
            return "数值落地"
        return "其他"

    counts = {}
    for row in DATA["cases"]:
        for f in row["baseline"].get("failures") or []:
            s = stage(f)
            counts[s] = counts.get(s, 0) + 1
    entries = sorted(counts.items(), key=lambda x: -x[1])
    w, h = 1200, 200 + len(entries) * 85
    img, d = canvas(w, h)
    center_text(d, (600, 50), "基线失败分类（按失败项计）", 26)
    maxv = max([v for _, v in entries] or [1])
    for i, (k, v) in enumerate(entries):
        y = 130 + i * 85
        d.text((180, y + 8), k, font=font(20), fill="#222", anchor="ra")
        bw = max(40, int(v / maxv * 650))
        d.rounded_rectangle([210, y, 210 + bw, y + 44], radius=5, fill="#C0504D")
        d.text((225 + bw, y + 8), f"{v} 项", font=font(20), fill="#222")
    img.save(SHOTS / "图3-3-基线失败分类.png")


def fig_compare():
    labels = ["基线", "第一轮", "第二轮"]
    keys = ["baseline", "round1", "round2"]
    rates = [(DATA["summaries"].get(k, {}).get("passRate") or 0) * 100 for k in keys]
    lat = [DATA["summaries"].get(k, {}).get("avgElapsedAllMs") or 0 for k in keys]
    img, d = canvas(1400, 620)
    center_text(d, (700, 45), "三版通过率与平均端到端耗时", 26)
    base = 500
    d.line([120, base, 760, base], fill="#888", width=2)
    for i, v in enumerate(rates):
        x = 180 + i * 190
        bh = max(4, int(v * 3.6))
        d.rectangle([x, base - bh, x + 100, base], fill="#4F81BD")
        center_text(d, (x + 50, base - bh - 18), f"{v:.1f}%", 20)
        center_text(d, (x + 50, base + 26), labels[i], 20)
    d.line([820, base, 1340, base], fill="#888", width=2)
    maxlat = max(lat or [1])
    for i, v in enumerate(lat):
        x = 880 + i * 150
        bh = max(4, int(v / maxlat * 330))
        d.rectangle([x, base - bh, x + 80, base], fill="#9BBB59")
        center_text(d, (x + 40, base - bh - 18), f"{int(v)} ms", 18)
        center_text(d, (x + 40, base + 26), labels[i], 20)
    img.save(SHOTS / "图3-4-三版对比.png")


if __name__ == "__main__":
    fig_flow()
    fig_categories()
    fig_failures()
    fig_compare()
    print("figures saved")
