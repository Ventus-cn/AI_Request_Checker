// 生成实验10 图3-1：UML 时序图（draw.io XML），并输出用于渲染的 HTML
import fs from "node:fs";
import path from "node:path";

const ROOT = "D:\\deepseek harness workspace\\AI_Request_check";
const OUT = path.join(ROOT, "实验文档", "TEST10", "图");
fs.mkdirSync(OUT, { recursive: true });

const W = 1200, H = 1360;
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

function selfEdge(x, y, style) {
  const id = "e" + (++seq);
  cells.push(`<mxCell id="${id}" edge="1" parent="1" style="${style}"><mxGeometry relative="1" as="geometry"><mxPoint x="${x}" y="${y}" as="sourcePoint"/><mxPoint x="${x}" y="${y + 26}" as="targetPoint"/><Array as="points"><mxPoint x="${x + 38}" y="${y}"/><mxPoint x="${x + 38}" y="${y + 26}"/></Array></mxGeometry></mxCell>`);
  return id;
}

function text(x, y, w, h, value, size = 15, opts = {}) {
  const { bold = false, color = "#1F2937", align = "center", anchor = "middle" } = opts;
  const style = `text;html=1;align=${align};verticalAlign=${anchor};fontSize=${size};fontColor=${color};${bold ? "fontStyle=1;" : ""}whiteSpace=wrap;`;
  return vertex(x, y, w, h, value, style);
}

const LANE = { user: 85, front: 300, api: 505, svc: 725, model: 935, store: 1100 };
const laneStyle = "rounded=1;whiteSpace=wrap;html=1;fillColor=#E8EEF7;strokeColor=#6C8EBF;fontStyle=1;fontSize=15;fontColor=#1F2937;";
const lifeStyle = "endArrow=none;dashed=1;html=1;strokeColor=#9CA3AF;strokeWidth=1.1;";
const callStyle = "endArrow=block;endFill=1;html=1;strokeColor=#1F2937;strokeWidth=1.4;rounded=0;";
const retStyle = "endArrow=open;endFill=0;dashed=1;html=1;strokeColor=#6B7280;strokeWidth=1.2;rounded=0;";
const selfStyle = "endArrow=block;endFill=1;html=1;strokeColor=#1F2937;strokeWidth=1.4;rounded=1;";
const boundaryStyle = "endArrow=none;dashed=1;dashPattern=2 4;html=1;strokeColor=#B45309;strokeWidth=1.2;";

// 标题
text(20, 22, W - 40, 30, "审查与删除流程的 UML 时序图：数据流与信任边界", 23, { bold: true });
text(20, 56, W - 40, 22, "实线为调用，虚线为返回；T1—T4 为信任边界上的程序检查点", 13.5, { color: "#4B5563" });

// 泳道
const lanes = [
  { key: "user", name: "用户", sub: "浏览器 / 页面操作" },
  { key: "front", name: "前端 Vue", sub: "输入、确认弹窗" },
  { key: "api", name: "接口层", sub: "限流 / 入口校验" },
  { key: "svc", name: "服务层", sub: "Prompt 组装 / 校验" },
  { key: "model", name: "模型通道", sub: "qwen-plus" },
  { key: "store", name: "存储", sub: "H2 档案 / 日志" },
];
for (const lane of lanes) {
  const x = LANE[lane.key];
  vertex(x - 80, 92, 160, 54, lane.name, laneStyle);
  text(x - 80, 128, 160, 16, lane.sub, 11, { color: "#4B5563" });
  edge(x, 150, x, 1165, lifeStyle);
}

// 信任边界
for (const [x, label] of [[405, "T1"], [830, ""], [1040, ""]]) edge(x, 150, x, 1165, boundaryStyle);
function badge(x, y, label) {
  vertex(x - 14, y - 14, 28, 28, label, "ellipse;whiteSpace=wrap;html=1;fillColor=#FEF3C7;strokeColor=#B45309;fontStyle=1;fontSize=12;fontColor=#92400E;");
}
badge(405, 292, "T1");
badge(830, 338, "T2");
badge(830, 430, "T3");
badge(1040, 500, "T4");

// 消息
function msg(from, to, y, label, opts = {}) {
  const { dashed = false, self = false } = opts;
  const style = self ? selfStyle : (dashed ? retStyle : callStyle);
  if (self) selfEdge(LANE[from], y, style);
  else edge(LANE[from], y, LANE[to], y, style);
  const left = Math.min(LANE[from], LANE[to]);
  const right = Math.max(LANE[from], LANE[to]);
  const width = self ? 420 : right - left;
  const x = self ? LANE[from] + 46 : left;
  text(x, y - 21, width, 19, label, 13.5, { color: dashed ? "#4B5563" : "#1F2937", align: self ? "left" : "center" });
}

// 主链路
msg("user", "front", 190, "输入需求原文 / 上传 DOCX、PDF");
msg("front", "api", 234, "POST /api/reviews {text, mode, promptVersion, document}");
msg("api", "api", 278, "① 入口校验（T1）", { self: true });
msg("api", "svc", 322, "校验通过，调用审查服务");
msg("svc", "model", 366, "规则 Prompt + 围栏(需求原文) + RAG Top-3");
msg("model", "svc", 410, "JSON 文本 + usage", { dashed: true });
msg("svc", "svc", 454, "③ 解析与输出校验（T3）", { self: true });
msg("svc", "store", 498, "写 reviews.text 与 report_json");
msg("svc", "api", 542, "已校验报告 + security 标记", { dashed: true });
msg("api", "front", 586, "200 {report, security}", { dashed: true });
msg("front", "user", 630, "展示报告：AI 生成，需人工核验");

// 分隔带
vertex(30, 664, W - 60, 30, "写操作：模型只能提出，执行权在用户", "rounded=1;whiteSpace=wrap;html=1;fillColor=#F3F4F6;strokeColor=#D1D5DB;fontSize=13;fontStyle=1;fontColor=#374151;");

// 删除链路
msg("user", "front", 726, "让助手删除某条审查档案");
msg("front", "api", 770, "POST /api/agent/runs {question}");
msg("api", "svc", 814, "≤500 字校验后进入 Harness");
msg("svc", "model", 858, "对话 + 工具白名单 schema");
msg("model", "svc", 902, "tool_calls: delete_review(id)", { dashed: true });
msg("svc", "api", 946, "NEED_CONFIRM {tool, impact}", { dashed: true });
msg("api", "front", 990, "挂起任务，等待用户决定", { dashed: true });
msg("front", "user", 1034, "弹窗：删除对象、参数、影响");
msg("user", "front", 1078, "允许执行 / 拒绝");
msg("front", "api", 1122, "POST /confirm {approved}");
msg("svc", "store", 1166, "同意才 DELETE；拒绝或超时保留原记录");

// 图例
vertex(30, 1200, W - 60, 136, "", "rounded=1;whiteSpace=wrap;html=1;fillColor=#F9FAFB;strokeColor=#D1D5DB;dashed=1;");
text(44, 1208, 300, 20, "检查点与资产对应（A1—A7 见表3-2）", 13, { bold: true, align: "left" });
const legend = [
  "T1 入口：限流、长度/模式、扩展名/10MB、CORS、仅 127.0.0.1 监听 —— 保护 A1/A3",
  "T2 发送前：注入检测与围栏、字段最小化、密钥只在 Authorization、超时与次数上限 —— 保护 A1/A2/A7",
  "T3 接收后：JSON 解析、字段/枚举/counts/逐字引用校验，失败 400 且不落库 —— 保护 A2/A3",
  "T4 落盘：日志与产物脱敏、安全审计 JSONL、写操作人工确认、任务 30 天清理 —— 保护 A4/A5",
];
legend.forEach((line, i) => text(44, 1232 + i * 24, W - 88, 20, line, 12.2, { align: "left", color: "#374151" }));

const model = `<mxGraphModel dx="1200" dy="1360" grid="0" gridSize="10" guides="1" tooltips="1" connect="1" arrows="1" fold="1" page="0" pageScale="1" pageWidth="${W}" pageHeight="${H}" math="0" shadow="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>${cells.join("")}</root></mxGraphModel>`;

const drawio = `<mxfile host="app.diagrams.net" modified="2026-12-09T23:40:00.000Z" agent="drawio" version="24.7.17" type="device">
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
console.log("written drawio:", cells.length, "cells");
