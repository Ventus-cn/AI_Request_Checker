# -*- coding: utf-8 -*-
"""生成实验8 报告用的 draw.io 源文件（UML 顺序图 + 状态机图），再用 draw.io CLI 导出 PNG。

运行：python build_drawio_figures.py
输出：实验文档/TEST8/图/实验8-集成顺序图.drawio、实验8-任务状态图.drawio
"""
from pathlib import Path
from xml.sax.saxutils import escape

OUT = Path(r"D:\deepseek harness workspace\AI_Request_check\实验文档\TEST8\图")

TITLE_STYLE = ("text;html=1;strokeColor=none;fillColor=none;align=center;"
               "verticalAlign=middle;whiteSpace=wrap;rounded=0;fontSize=26;fontStyle=1;")
SUB_STYLE = ("text;html=1;strokeColor=none;fillColor=none;align=center;"
             "verticalAlign=middle;whiteSpace=wrap;rounded=0;fontSize=14;fontColor=#555555;")
LABEL_STYLE = ("text;html=1;strokeColor=none;fillColor=none;align=center;"
               "verticalAlign=middle;whiteSpace=wrap;rounded=0;fontSize=13;fontColor=#1f2a44;")
LABEL_LEFT = LABEL_STYLE + "align=left;"
LIFE_STYLE = ("shape=umlLifeline;perimeter=lifelinePerimeter;whiteSpace=wrap;html=1;"
              "container=0;collapsible=0;recursiveResize=0;outlineConnect=0;size=54;"
              "fillColor=#eef2ff;strokeColor=#4f6bed;fontColor=#1f2a44;fontSize=14;")
MSG_STYLE = "edgeStyle=none;html=1;endArrow=block;rounded=0;strokeColor=#1f2a44;fontSize=13;"
RET_STYLE = MSG_STYLE + "dashed=1;strokeColor=#6b7280;"
NOTE_STYLE = ("shape=note;whiteSpace=wrap;html=1;size=14;fillColor=#fff7e0;"
              "strokeColor=#d6a400;fontColor=#5b4200;fontSize=13;align=left;spacingLeft=8;")
TRUST_STYLE = ("shape=note;whiteSpace=wrap;html=1;size=14;fillColor=#e8f1ff;"
               "strokeColor=#2f6fbd;fontColor=#123a66;fontSize=13;align=left;spacingLeft=8;")
STATE_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=12;fillColor=#ffffff;"
               "strokeColor=#31456b;strokeWidth=2;fontColor=#1f2a44;fontSize=15;fontStyle=1;")
OK_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=12;fillColor=#e8f5e9;"
            "strokeColor=#2e7d32;strokeWidth=2;fontColor=#1b5e20;fontSize=15;fontStyle=1;")
BAD_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=12;fillColor=#fdecea;"
             "strokeColor=#c62828;strokeWidth=2;fontColor=#7f1d1d;fontSize=15;fontStyle=1;")
WARN_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=12;fillColor=#fff4e0;"
              "strokeColor=#ef6c00;strokeWidth=2;fontColor=#7a3d00;fontSize=15;fontStyle=1;")
GRAY_STYLE = ("rounded=1;whiteSpace=wrap;html=1;arcSize=12;fillColor=#f1f3f6;"
              "strokeColor=#616161;strokeWidth=2;fontColor=#212121;fontSize=15;fontStyle=1;")
DASHED_STYLE = GRAY_STYLE + "dashed=1;"
EDGE_STYLE = "edgeStyle=none;html=1;endArrow=block;rounded=0;strokeColor=#31456b;"
EDGE_DASHED = "edgeStyle=none;html=1;endArrow=block;rounded=0;strokeColor=#6b7280;dashed=1;"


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
        ("u", "<b>用户</b><br>浏览器操作", 120),
        ("f", "<b>前端 Vue</b><br>审查档案面板", 400),
        ("t", "<b>任务接口</b><br>AcceptanceTaskController", 720),
        ("s", "<b>任务状态库</b><br>acceptance_tasks", 1020),
        ("m", "<b>模型通道</b><br>qwen-plus", 1300),
        ("r", "<b>审查档案库</b><br>reviews", 1600),
    ]
    top, height = 140, 1180
    cells = [
        cell("title", "验收标准生成的集成顺序（界面、任务、状态库、模型与档案库）", TITLE_STYLE, 320, 30, 1460, 40),
        cell("sub", "实线为调用，虚线为轮询/返回；黄色为等待步骤，蓝色为信任级别变化的位置", SUB_STYLE, 320, 74, 1460, 30),
    ]
    for lid, label, x in lanes:
        cells.append(cell(lid, label, LIFE_STYLE, x, top, 160, height))
    cx = {lid: x + 80 for lid, _, x in lanes}

    def ratio(y):
        return round((y - top) / height, 4)

    def msg(cid, a, b, y, text, style=MSG_STYLE):
        cells.append(edge(cid, a, b, style, 0.5, ratio(y), 0.5, ratio(y), []))
        cells.append(cell(cid + "_l", text, LABEL_STYLE,
                          (cx[a] + cx[b]) // 2 - 190, y - 30, 380, 24))

    msg("m1", "u", "f", 250, "打开档案，点击“生成验收标准”")
    msg("m2", "f", "t", 310, "POST /api/acceptance/tasks")
    msg("m3", "t", "r", 370, "读取档案正文与检索片段快照")
    msg("m4", "t", "s", 430, "写入任务：QUEUED + 输入快照")
    msg("m5", "t", "f", 490, "202 {taskId, status}", RET_STYLE)
    msg("m6", "f", "t", 560, "GET /tasks/{id} 轮询（1.2 s）", RET_STYLE)
    msg("m7", "t", "s", 620, "更新 RUNNING + phase")
    msg("m8", "t", "m", 750, "调用模型（等待，读超时 60 s）")
    msg("m9", "m", "t", 800, "JSON 文本 + usage", RET_STYLE)
    msg("m10", "t", "s", 930, "写入终态 + 结果 + 检查 + 耗时")
    msg("m11", "t", "f", 990, "已生成 / 生成失败 / 已拒绝 / 已取消", RET_STYLE)
    msg("m12", "f", "u", 1050, "展示结果与检查：AI 结果需人工核验", RET_STYLE)
    msg("m13", "u", "f", 1110, "编辑 / 保存到档案 / 重新生成 / 降级 / 转人工")
    msg("m14", "f", "t", 1170, "PUT /tasks/{id}/result 或 POST /apply")
    msg("m15", "t", "s", 1220, "edited / decision=ACCEPTED / appliedAt")
    msg("m16", "t", "r", 1280, "写 review.acceptanceJson（用户确认后，幂等）")

    cells += [
        cell("wait", "等待：界面只显示“处理中 + 阶段 + 已用时间”，<br>不显示百分比；可取消", NOTE_STYLE, 800, 630, 360, 66),
        cell("check", "解析 JSON + 程序检查<br>（结构 / 逐字引用 / GWT / 覆盖）", NOTE_STYLE, 800, 815, 360, 66),
        cell("tb1", "① 用户输入进入后端：<br>长度/范围/状态由后端校验，前端的限制不算数", TRUST_STYLE, 1840, 280, 400, 66),
        cell("tb2", "② 档案正文进入模型上下文：<br>原文只当数据，注入指令不执行", TRUST_STYLE, 1840, 380, 400, 66),
        cell("tb3", "③ 模型输出进入系统：<br>先解析与程序检查，再展示/保存", TRUST_STYLE, 1840, 800, 400, 66),
        cell("tb4", "④ 写档案：状态须为 SUCCEEDED 且用户确认；<br>重复保存幂等", TRUST_STYLE, 1840, 1330, 400, 66),
        cell("legend", "说明：任务接口、状态库、档案库同属后端；模型密钥只在后端环境变量中。", SUB_STYLE, 60, 1390, 2180, 30),
    ]
    return (
        '<mxGraphModel dx="1600" dy="1000" grid="1" gridSize="10" guides="1" tooltips="1" connect="1" '
        'arrows="1" fold="1" page="1" pageScale="1" pageWidth="2300" pageHeight="1480" math="0" shadow="0">'
        '<root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>"
    )


def state_xml():
    cells = [
        cell("title", "验收标准任务的状态与转换条件", TITLE_STYLE, 300, 30, 1000, 40),
        cell("sub", "终态只读；重新生成、规则降级、转人工都会创建新任务（retryOf 指向原任务）", SUB_STYLE, 250, 74, 1100, 30),
        cell("q", "<b>排队中 QUEUED</b><br>已落库，等待线程", STATE_STYLE, 80, 150, 230, 86),
        cell("run", "<b>处理中 RUNNING</b><br>调用模型 / 程序检查", STATE_STYLE, 460, 150, 230, 86),
        cell("ok", "<b>已生成 SUCCEEDED</b><br>结果可用，可编辑/保存", OK_STYLE, 900, 100, 250, 86),
        cell("chk", "<b>校验未通过 CHECK_FAILED</b><br>引用/覆盖不达标", BAD_STYLE, 900, 230, 250, 86),
        cell("fail", "<b>生成失败 FAILED</b><br>超时/异常/格式错误", BAD_STYLE, 900, 370, 250, 86),
        cell("ref", "<b>已拒绝 REFUSED</b><br>范围预检，未调模型", WARN_STYLE, 900, 510, 250, 86),
        cell("can", "<b>已取消 CANCELLED</b><br>用户取消，迟到结果丢弃", GRAY_STYLE, 460, 570, 230, 86),
        cell("new", "<b>新任务</b><br>重试 / 规则流程 / 人工", DASHED_STYLE, 80, 400, 230, 86),
        # 边（无标签，标签单独放，避免压住状态框）
        edge("e1", "q", "run", EDGE_STYLE, 1, 0.5, 0, 0.5, []),
        edge("e2", "run", "ok", EDGE_STYLE, 1, 0.3, 0, 0.5, [(760, 176), (760, 143)]),
        edge("e3", "run", "chk", EDGE_STYLE, 1, 0.7, 0, 0.5, [(810, 210), (810, 273)]),
        edge("e4", "run", "fail", EDGE_STYLE, 1, 0.85, 0, 0.5, [(860, 223), (860, 413)]),
        edge("e5", "run", "ref", EDGE_STYLE, 1, 0.95, 0, 0.5, [(880, 231), (880, 553)]),
        edge("e6", "run", "can", EDGE_STYLE, 0.5, 1, 0.5, 0, []),
        edge("e7", "q", "can", EDGE_STYLE, 0.5, 1, 0, 0.5, [(195, 613)]),
        edge("e8", "can", "new", EDGE_DASHED, 0, 0.5, 1, 0.5, [(380, 613), (380, 443)]),
        # 标签
        cell("l1", "线程取到任务", LABEL_STYLE, 316, 168, 140, 22),
        cell("l2", "4 项检查通过", LABEL_STYLE, 690, 128, 170, 22),
        cell("l3", "3 次仍未通过", LABEL_STYLE, 700, 258, 170, 22),
        cell("l4", "模型异常/超时/解析失败", LABEL_STYLE, 660, 388, 220, 22),
        cell("l5", "范围预检命中（不调用模型）", LABEL_STYLE, 640, 528, 240, 22),
        cell("l6", "取消（处理中只置标记，迟到结果丢弃）", LABEL_LEFT, 590, 340, 250, 22),
        cell("l7", "排队中取消", LABEL_STYLE, 200, 588, 150, 22),
        cell("l8", "重新发起", LABEL_LEFT, 386, 515, 110, 22),
    ]
    cells += [
        cell("note", "并发与一致性约定：<br>"
             "① 同档案 + 同 Prompt 版本 + 同模式存在排队/处理中任务时，重复提交返回同一 taskId（duplicate=true）。<br>"
             "② 取消是协作式的：排队任务立即取消；处理中的任务等当前模型调用返回后丢弃结果，迟到结果不覆盖终态。<br>"
             "③ 终态不可覆盖；重新生成、降级、转人工都创建新任务，原任务保留可追溯。<br>"
             "④ 保存到档案幂等：appliedAt 非空时再次 apply 返回同一 savedAt，不重复写入。",
             NOTE_STYLE, 80, 720, 1150, 150),
        cell("legend", "说明：绿色为成功终态，红色为失败/未通过，橙色为拒绝，灰色为已取消或新任务。", SUB_STYLE, 80, 890, 1150, 30),
    ]
    return (
        '<mxGraphModel dx="1600" dy="1000" grid="1" gridSize="10" guides="1" tooltips="1" connect="1" '
        'arrows="1" fold="1" page="1" pageScale="1" pageWidth="1500" pageHeight="960" math="0" shadow="0">'
        '<root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>"
    )


def wrap(model: str) -> str:
    return ('<mxfile host="drawio" modified="2026-11-29T00:00:00.000Z" agent="dsh" version="32.7.4">'
            '<diagram id="page-1" name="Page-1">' + model + "</diagram></mxfile>")


OUT.mkdir(parents=True, exist_ok=True)
(OUT / "实验8-集成顺序图.drawio").write_text(wrap(sequence_xml()), encoding="utf-8")
(OUT / "实验8-任务状态图.drawio").write_text(wrap(state_xml()), encoding="utf-8")
print("written", OUT)

