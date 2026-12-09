// 生成实验10 图3-1：需求审查与删除流程时序图（draw.io XML）
import fs from "node:fs";
import path from "node:path";

const ROOT = "D:\\deepseek harness workspace\\AI_Request_check";
const OUT = path.join(ROOT, "实验文档", "TEST10", "图");
fs.mkdirSync(OUT, { recursive: true });

const W = 1120, H = 1140;
let seq = 0;
const cells = [];
const esc = (s) => String(s).replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;");

function vertex(x, y, w, h, value, style) {
  const id = "v" + (++seq);
  cells.push(`<mxCell id="${id}" value="${esc(value)}" style="${style}" vertex="1" parent="1"><mxGeometry x="${x}" y="${y}" width="${w}" height="${h}" as="geometry"/></mxCell>`);
  return id;
}

function edge(x1, y1, x2, y2, style) {
  const id = "e" + (++seq);
  cells.push(`<mxCell id="${id}" edge="1" parent="1" style="${style}"><mxGeometry relative="1" as="geometry"><mxPoint x="${x1}" y="${y1}" as="sourcePoint"/><mxPoint x="${x2}" y="${y2}" as="targetPoint"/></mxGeometry></mxCell>`);
  return id;
}

function text(x, y, w, h, value, size = 15, opts = {}) {
  const { bold = false, color = "#1F2937", align = "center" } = opts;
  return vertex(x, y, w, h, value, `text;html=1;align=${align};verticalAlign=middle;fontSize=${size};fontColor=${color};${bold ? "fontStyle=1;" : ""}whiteSpace=wrap;`);
}

const LANE = { user: 80, front: 272, api: 464, svc: 656, model: 848, db: 1040 };
const boxStyle = "rounded=0;whiteSpace=wrap;html=1;fillColor=#DAE8FC;strokeColor=#6C8EBF;fontSize=14;fontColor=#1F2937;";
const lifeStyle = "endArrow=none;dashed=1;html=1;strokeColor=#AAB4C0;strokeWidth=1;";
const callStyle = "endArrow=block;endFill=1;html=1;strokeColor=#333333;strokeWidth=1.2;";
const retStyle = "endArrow=open;endFill=0;dashed=1;html=1;strokeColor=#666666;strokeWidth=1.1;";
const boundaryStyle = "endArrow=none;dashed=1;dashPattern=2 4;html=1;strokeColor=#B45309;strokeWidth=1;";

text(20, 18, W - 40, 28, "需求审查与删除流程时序图", 20, { bold: true });

const lanes = [
  { key: "user", name: "用户" },
  { key: "front", name: "前端页面" },
  { key: "api", name: "接口层" },
  { key: "svc", name: "服务层" },
  { key: "model", name: "模型服务" },
  { key: "db", name: "数据库与日志" },
];
for (const lane of lanes) {
  const x = LANE[lane.key];
  vertex(x - 72, 72, 144, 44, lane.name, boxStyle);
  vertex(x - 72, 100, 144, 16, "", "text;html=1;strokeColor=none;fillColor=none;");
  edge(x, 116, x, 1050, lifeStyle);
}

// 信任边界
for (const x of [368, 752, 940]) edge(x, 116, x, 1050, boundaryStyle);
function badge(x, y, label) {
  vertex(x - 12, y - 12, 24, 24, label, "ellipse;whiteSpace=wrap;html=1;fillColor=#FEF3C7;strokeColor=#B45309;fontSize=11;fontStyle=1;fontColor=#92400E;");
}
badge(368, 322, "T1");
badge(752, 366, "T2");
badge(752, 412, "T3");
badge(940, 458, "T4");

// 激活条
vertex(LANE.api - 5, 286, 10, 130, "", "rounded=0;whiteSpace=wrap;html=1;fillColor=#FFFFFF;strokeColor=#666666;");
vertex(LANE.svc - 5, 286, 10, 220, "", "rounded=0;whiteSpace=wrap;html=1;fillColor=#FFFFFF;strokeColor=#666666;");
vertex(LANE.model - 5, 330, 10, 100, "", "rounded=0;whiteSpace=wrap;html=1;fillColor=#FFFFFF;strokeColor=#666666;");

function msg(from, to, y, label, opts = {}) {
  const { dashed = false } = opts;
  edge(LANE[from], y, LANE[to], y, dashed ? retStyle : callStyle);
  const left = Math.min(LANE[from], LANE[to]);
  const right = Math.max(LANE[from], LANE[to]);
  text(left, y - 20, right - left, 18, label, 13.5, { color: dashed ? "#555555" : "#1F2937" });
}

msg("user", "front", 190, "输入需求或上传文档");
msg("front", "api", 236, "提交审查请求（需求文本、审查模式）");
msg("api", "svc", 282, "校验通过，开始审查");
msg("svc", "model", 328, "发送需求原文与检索片段");
msg("model", "svc", 374, "返回审查结果", { dashed: true });
msg("svc", "db", 420, "保存原文与审查报告");
msg("svc", "front", 466, "返回报告", { dashed: true });
msg("front", "user", 512, "展示审查结果");

vertex(24, 548, W - 48, 28, "删除档案（需人工确认）", "text;html=1;align=center;verticalAlign=middle;fontSize=13;fontColor=#555555;fillColor=#F3F4F6;strokeColor=#D1D5DB;rounded=0;");

msg("user", "front", 602, "请求删除档案");
msg("front", "api", 648, "提交删除请求");
msg("api", "svc", 694, "进入 Agent 处理");
msg("svc", "model", 740, "请求生成工具调用");
msg("model", "svc", 786, "返回 delete_review 调用", { dashed: true });
msg("svc", "front", 832, "等待用户确认", { dashed: true });
msg("front", "user", 878, "弹出确认框（对象与影响）");
msg("user", "front", 924, "允许 / 拒绝");
msg("front", "svc", 970, "提交确认结果");
msg("svc", "db", 1016, "允许则删除，拒绝则保留");

text(24, 1062, W - 48, 22, "T1 入口校验    T2 发送模型    T3 输出校验    T4 写盘脱敏", 12.5, { color: "#666666" });

const model = `<mxGraphModel dx="1120" dy="1140" grid="0" gridSize="10" guides="1" tooltips="1" connect="1" arrows="1" fold="1" page="0" pageScale="1" pageWidth="${W}" pageHeight="${H}" math="0" shadow="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>${cells.join("")}</root></mxGraphModel>`;

const drawio = `<mxfile host="app.diagrams.net" modified="2026-12-10T00:30:00.000Z" agent="drawio" version="24.7.17" type="device">
  <diagram id="seq-page" name="审查时序图">
    ${model}
  </diagram>
</mxfile>`;
fs.writeFileSync(path.join(OUT, "审查时序图.drawio"), drawio, "utf8");
fs.writeFileSync(path.join(OUT, "审查时序图.mxgraph"), model, "utf8");

const payload = JSON.stringify({ xml: model });
const html = `<!doctype html><html lang="zh"><head><meta charset="utf-8">
<style>html,body{margin:0;padding:0;background:#fff}#c{width:${W}px;height:${H}px}</style>
<script src="viewer-static.min.js"></script></head>
<body><div id="c" class="mxgraph" data-mxgraph='${payload.replaceAll("'", "&#39;")}'></div>
<script>GraphViewer.createViewerForElement(document.querySelector('.mxgraph'));</script></body></html>`;
fs.writeFileSync(path.join(OUT, "审查时序图.html"), html, "utf8");
console.log("written", cells.length, "cells");
