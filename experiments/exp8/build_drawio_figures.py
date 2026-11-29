# -*- coding: utf-8 -*-
"""生成实验8 报告用的 draw.io 源文件（UML 顺序图 + 状态机图），再用 draw.io CLI 导出 PNG。

按要求只保留图本身：没有标题、说明、图例或备注框，只有生命线/消息与状态/迁移。
运行：python build_drawio_figures.py
"""
from pathlib import Path
from xml.sax.saxutils import escape

OUT = Path(r"D:\deepseek harness workspace\AI_Request_check\实验文档\TEST8\图")

LIFE_STYLE = ("shape=umlLifeline;perimeter=lifelinePerimeter;whiteSpace=wrap;html=1;"
              "container=0;collapsible=0;recursiveResize=0;outlineConnect=0;size=46;"
              "fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;fontSize=13;")
MSG_STYLE = "edgeStyle=none;html=1;endArrow=block;endFill=1;rounded=0;strokeColor=#000000;fontColor=#000000;fontSize=12;"
RET_STYLE = MSG_STYLE + "dashed=1;"
LABEL_STYLE = ("text;html=1;strokeColor=none;fillColor=none;align=center;"
               "verticalAlign=middle;whiteSpace=wrap;rounded=0;fontSize=12;fontColor=#000000;")
STATE_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=10;fillColor=#ffffff;"
               "strokeColor=#000000;strokeWidth=1.5;fontColor=#000000;fontSize=14;")
DASHED_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=10;fillColor=#ffffff;"
                "strokeColor=#000000;strokeWidth=1.5;dashed=1;fontColor=#000000;fontSize=14;")
EDGE_STYLE = "edgeStyle=none;html=1;endArrow=block;endFill=1;rounded=0;strokeColor=#000000;"


def cell(cid, value, style, x, y, w, h):
    return (f'<mxCell id="{cid}" value="{escape(value, {chr(34): "&quot;"})}" style="{style}" vertex="1" parent="1">'
            f'<mxGeometry x="{x}" y="{y}" width="{w}" height="{h}" as="geometry"/></mxCell>')


def edge(cid, source, target, style, sx, sy, tx, ty, points):
    pts = "".join(f'<mxPoint x="{x}" y="{y}"/>' for x, y in points)
    arr = f'<Array as="points">{pts}</Array>' if points else ""
    st = f"exitX={sx};exitY={sy};exitDx=0;exitDy=0;entryX={tx};entryY={ty};entryDx=0;entryDy=0;{style}"
    return (f'<mxCell id="{cid}" style="{st}" edge="1" parent="1" source="{source}" target="{target}">'
            f'<mxGeometry relative="1" as="geometry">{arr}</mxGeometry></mxCell>')


def sequence_xml():
    lanes = [
        ("u", "用户", 100),
        ("f", "前端 Vue", 380),
        ("t", "任务接口", 680),
        ("s", "任务状态库", 980),
        ("m", "模型通道", 1260),
        ("r", "审查档案库", 1560),
    ]
    top, height = 60, 1220
    cells = []
    for lid, label, x in lanes:
        cells.append(cell(lid, label, LIFE_STYLE, x, top, 160, height))
    cx = {lid: x + 80 for lid, _, x in lanes}

    def ratio(y):
        return round((y - top) / height, 4)

    def msg(cid, a, b, y, text, style=MSG_STYLE):
        cells.append(edge(cid, a, b, style, 0.5, ratio(y), 0.5, ratio(y), []))
        cells.append(cell(cid + "_l", text, LABEL_STYLE, (cx[a] + cx[b]) // 2 - 200, y - 26, 400, 22))

    msg("m1", "u", "f", 150, "打开档案，点击“生成验收标准”")
    msg("m2", "f", "t", 220, "POST /acceptance/tasks")
    msg("m3", "t", "r", 290, "读取档案正文与检索片段")
    msg("m4", "t", "s", 360, "写入任务：QUEUED")
    msg("m5", "t", "f", 430, "202 {taskId, status}", RET_STYLE)
    msg("m6", "f", "t", 510, "GET /tasks/{id} 轮询", RET_STYLE)
    msg("m7", "t", "s", 580, "更新 RUNNING + phase")
    msg("m8", "t", "m", 700, "调用模型（等待，超时 60 s）")
    msg("m9", "m", "t", 780, "JSON 文本 + usage", RET_STYLE)
    msg("m10", "t", "s", 900, "写入终态 + 结果 + 检查")
    msg("m11", "t", "f", 970, "已生成 / 生成失败 / 已拒绝", RET_STYLE)
    msg("m12", "f", "u", 1040, "展示结果与检查", RET_STYLE)
    msg("m13", "u", "f", 1110, "编辑 / 保存 / 重新生成 / 转人工")
    msg("m14", "f", "t", 1180, "PUT /result 或 POST /apply")
    msg("m15", "t", "s", 1220, "edited / decision / appliedAt")
    msg("m16", "t", "r", 1260, "写档案 acceptanceJson")
    return ('<mxGraphModel dx="1400" dy="900" grid="1" gridSize="10" guides="1" tooltips="1" connect="1" '
            'arrows="1" fold="1" page="1" pageScale="1" pageWidth="1800" pageHeight="1360" math="0" shadow="0">'
            '<root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>")


def state_xml():
    cells = [
        cell("q", "排队中", STATE_STYLE, 60, 100, 170, 64),
        cell("run", "处理中", STATE_STYLE, 360, 100, 170, 64),
        cell("ok", "已生成", STATE_STYLE, 740, 60, 190, 64),
        cell("chk", "校验未通过", STATE_STYLE, 740, 190, 190, 64),
        cell("fail", "生成失败", STATE_STYLE, 740, 320, 190, 64),
        cell("ref", "已拒绝", STATE_STYLE, 740, 450, 190, 64),
        cell("can", "已取消", STATE_STYLE, 360, 450, 170, 64),
        cell("new", "新任务", DASHED_STYLE, 60, 300, 170, 64),
        edge("e1", "q", "run", EDGE_STYLE, 1, 0.5, 0, 0.5, []),
        edge("e2", "run", "ok", EDGE_STYLE, 1, 0.3, 0, 0.5, [(660, 119), (660, 92)]),
        edge("e3", "run", "chk", EDGE_STYLE, 1, 0.7, 0, 0.5, [(700, 145), (700, 222)]),
        edge("e4", "run", "fail", EDGE_STYLE, 1, 0.85, 0, 0.5, [(700, 154), (700, 352)]),
        edge("e5", "run", "ref", EDGE_STYLE, 1, 0.95, 0, 0.5, [(700, 161), (700, 482)]),
        edge("e6", "run", "can", EDGE_STYLE, 0.5, 1, 0.5, 0, []),
        edge("e7", "q", "can", EDGE_STYLE, 0.5, 1, 0, 0.5, [(145, 482)]),
        edge("e8", "can", "new", "edgeStyle=none;html=1;endArrow=block;endFill=1;rounded=0;strokeColor=#000000;dashed=1;",
             0, 0.5, 1, 0.5, [(300, 482), (300, 332)]),
        cell("l1", "取到任务", LABEL_STYLE, 240, 112, 110, 20),
        cell("l2", "检查通过", LABEL_STYLE, 600, 72, 120, 20),
        cell("l3", "3 次未通过", LABEL_STYLE, 570, 200, 120, 20),
        cell("l4", "超时/异常", LABEL_STYLE, 570, 330, 120, 20),
        cell("l5", "范围预检", LABEL_STYLE, 570, 460, 120, 20),
        cell("l6", "取消", LABEL_STYLE, 455, 280, 40, 20),
        cell("l7", "排队取消", LABEL_STYLE, 150, 458, 100, 20),
        cell("l8", "重新发起", LABEL_STYLE, 175, 400, 110, 20),
    ]
    return ('<mxGraphModel dx="1200" dy="800" grid="1" gridSize="10" guides="1" tooltips="1" connect="1" '
            'arrows="1" fold="1" page="1" pageScale="1" pageWidth="1000" pageHeight="560" math="0" shadow="0">'
            '<root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>")


def wrap(model: str) -> str:
    return ('<mxfile host="drawio" modified="2026-11-29T00:00:00.000Z" agent="dsh" version="32.7.4">'
            '<diagram id="page-1" name="Page-1">' + model + "</diagram></mxfile>")


OUT.mkdir(parents=True, exist_ok=True)
(OUT / "实验8-集成顺序图.drawio").write_text(wrap(sequence_xml()), encoding="utf-8")
(OUT / "实验8-任务状态图.drawio").write_text(wrap(state_xml()), encoding="utf-8")
print("written", OUT)
