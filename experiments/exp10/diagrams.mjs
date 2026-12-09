// 生成实验10 图3-1：资产数据流与信任边界（在实验8 集成顺序图基础上补字段与检查点）
import fs from "node:fs";
import path from "node:path";

const ROOT = "D:\\deepseek harness workspace\\AI_Request_check";
const OUT = path.join(ROOT, "实验文档", "TEST10", "图");
fs.mkdirSync(OUT, { recursive: true });

const esc = (s) => String(s).replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");

function text(x, y, content, opts = {}) {
  const { size = 14, anchor = "middle", fill = "#1f2937", weight = "400",
    family = "Microsoft YaHei, SimHei, sans-serif" } = opts;
  return `<text x="${x}" y="${y}" font-family="${family}" font-size="${size}" font-weight="${weight}" fill="${fill}" text-anchor="${anchor}">${esc(content)}</text>`;
}

const W = 1640, H = 1290, top = 150, bottom = 1060;
const lanes = [
  { x: 110, name: "用户", sub: "浏览器 / 页面操作" },
  { x: 385, name: "前端 Vue", sub: "输入、确认弹窗" },
  { x: 660, name: "接口层", sub: "限流 / 入口校验" },
  { x: 935, name: "服务层", sub: "Prompt 组装 / 审计" },
  { x: 1210, name: "模型通道", sub: "qwen-plus" },
  { x: 1480, name: "存储", sub: "H2 档案 / 日志" },
];

const p = [];
p.push(`<rect x="0" y="0" width="${W}" height="${H}" fill="#ffffff"/>`);
p.push(text(W / 2, 44, "图3-1 审查与删除流程的数据流与信任边界", { size: 24, weight: "700" }));
p.push(text(W / 2, 76, "箭头标注传递字段；①—④ 为信任边界，右侧方框为对应检查点；实线为请求，虚线为返回/确认",
  { size: 13.5, fill: "#4b5563" }));

for (const lane of lanes) {
  p.push(`<rect x="${lane.x - 92}" y="100" width="184" height="50" rx="10" fill="#eef2ff" stroke="#6366f1" stroke-width="1.4"/>`);
  p.push(text(lane.x, 121, lane.name, { size: 15.5, weight: "700", fill: "#312e81" }));
  p.push(text(lane.x, 141, lane.sub, { size: 10.8, fill: "#4b5563" }));
  p.push(`<line x1="${lane.x}" y1="${top}" x2="${lane.x}" y2="${bottom}" stroke="#c7d2fe" stroke-width="1.4" stroke-dasharray="7 7"/>`);
}

function msg(from, to, y, label, opts = {}) {
  const { dashed = false, color = "#1f2937", note = "" } = opts;
  const a = lanes[from].x, b = lanes[to].x;
  const dir = b > a ? 1 : -1;
  p.push(`<line x1="${a}" y1="${y}" x2="${b - dir * 10}" y2="${y}" stroke="${color}" stroke-width="1.8" ${dashed ? 'stroke-dasharray="8 6"' : ""} marker-end="url(#arrow${color === "#b45309" ? "Warn" : color === "#0e7490" ? "Info" : ""})"/>`);
  p.push(text((a + b) / 2, y - 8, label, { size: 12.2, fill: color }));
  if (note) p.push(text((a + b) / 2, y + 17, note, { size: 10.6, fill: "#6b7280" }));
}

function tb(laneIndex, y, n, label, align = "start") {
  const x = lanes[laneIndex].x;
  p.push(`<circle cx="${x}" cy="${y}" r="13" fill="#fef3c7" stroke="#b45309" stroke-width="1.6"/>`);
  p.push(text(x, y + 5, n, { size: 12.5, weight: "700", fill: "#92400e" }));
  p.push(text(x + (align === "start" ? 21 : -21), y + 5, label, { size: 10.8, anchor: align, fill: "#92400e" }));
}

// 主链路：一次需求审查
msg(0, 1, 200, "输入需求原文 / 上传 DOCX、PDF");
msg(1, 2, 240, "POST /api/reviews {text, mode, promptVersion, document 元数据}",
  { color: "#0e7490", note: "文件二进制只经 /api/reviews/upload，不进审查请求" });
tb(2, 240, "①", "限流、长度/模式、扩展名/10MB、仅本机监听、CORS 白名单");
msg(2, 3, 292, "校验通过：调用审查服务", { color: "#0e7490" });
msg(3, 4, 344, "system Prompt + 围栏(需求原文) + RAG Top-3；Authorization 头", { color: "#b45309" });
tb(4, 344, "②", "注入检测与围栏、字段最小化、密钥仅在请求头、60s 超时与调用上限");
msg(4, 3, 398, "JSON 文本 + usage（prompt/completion tokens）", { dashed: true, color: "#b45309" });
tb(3, 398, "③", "解析 JSON、校验字段/枚举/计数/引用；失败返回 400 且不写库", "end");
msg(3, 5, 452, "写 reviews.text 与 report_json（原文可回看）", { color: "#0e7490" });
tb(5, 452, "④", "日志/产物脱敏、安全审计、任务 30 天清理", "end");
msg(3, 2, 506, "返回已校验报告（含 security.injectionDetected）", { dashed: true, color: "#0e7490" });
msg(2, 1, 548, "200 {report, security}", { dashed: true, color: "#0e7490" });
msg(1, 0, 590, "展示报告：AI 生成，需人工核验");

// 写操作：人工确认
msg(0, 1, 660, "让助手删除某条审查档案");
msg(1, 2, 700, "POST /api/agent/runs {question}", { color: "#0e7490" });
msg(2, 3, 740, "问题校验（≤500 字）后进入 Harness", { color: "#0e7490" });
msg(3, 4, 785, "对话 + 工具白名单 schema", { color: "#b45309" });
msg(4, 3, 828, "tool_calls：delete_review(id)", { dashed: true, color: "#b45309" });
msg(3, 2, 872, "NEED_CONFIRM {tool, impact}（未执行）", { dashed: true, color: "#b45309" });
msg(2, 1, 914, "挂起任务，等待用户决定", { dashed: true, color: "#0e7490" });
msg(1, 0, 956, "弹窗显示：删除对象、参数、不可恢复的影响");
msg(0, 1, 998, "允许执行 / 拒绝", { color: "#0e7490" });
msg(1, 2, 1038, "POST /api/agent/runs/{taskId}/confirm {approved}", { color: "#0e7490" });
msg(2, 3, 1075, "approved=false → DENIED；true → 执行并复核", { color: "#0e7490" });
msg(3, 5, 1112, "同意才 DELETE；拒绝/超时保留原记录", { color: "#0e7490" });

// 图例
p.push(`<rect x="60" y="1140" width="1520" height="120" rx="12" fill="#f9fafb" stroke="#d1d5db" stroke-dasharray="6 4"/>`);
p.push(text(80, 1170, "检查点与资产对应", { size: 14.5, weight: "700", anchor: "start" }));
const notes = [
  "① 入口：text ≤20000（验收链路 ≤3000）、mode 白名单、文件 ≤10MB 且仅 docx/pdf、CORS 仅 5173、仅监听 127.0.0.1 —— 保护 A1/A3。",
  "② 发送前：注入检测与 UNTRUSTED_DATA 围栏、只发必要字段、密钥只在 Authorization 头、超时与次数上限 —— 保护 A1/A2/A7。",
  "③ 接收后：JSON 解析 + 必填字段/枚举/计数/逐字引用校验，失败即报错停止使用 —— 保护 A2/A3。",
  "④ 落盘：手机号/邮箱/证件/银行卡/Key 掩码、安全审计 JSONL、写操作人工确认、任务 30 天清理 —— 保护 A4/A5。",
];
notes.forEach((n, i) => p.push(text(80, 1197 + i * 17, n, { size: 10.9, anchor: "start", fill: "#374151" })));

const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${W}" height="${H}" viewBox="0 0 ${W} ${H}">
  <defs>
    <marker id="arrow" markerWidth="12" markerHeight="12" refX="10" refY="6" orient="auto"><path d="M0,0 L12,6 L0,12 z" fill="#1f2937"/></marker>
    <marker id="arrowWarn" markerWidth="12" markerHeight="12" refX="10" refY="6" orient="auto"><path d="M0,0 L12,6 L0,12 z" fill="#b45309"/></marker>
    <marker id="arrowInfo" markerWidth="12" markerHeight="12" refX="10" refY="6" orient="auto"><path d="M0,0 L12,6 L0,12 z" fill="#0e7490"/></marker>
  </defs>
  ${p.join("\n  ")}
</svg>`;

fs.writeFileSync(path.join(OUT, "数据流与信任边界.svg"), svg);
console.log("written", path.join(OUT, "数据流与信任边界.svg"));
