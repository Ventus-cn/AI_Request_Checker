import fs from "node:fs";
import path from "node:path";
import { launchChrome, openPage, ROOT, sleep } from "../exp8/lib/cdp.mjs";

const SHOTS = path.join(ROOT, "实验文档", "TEST9", "截图");

async function waitText(page, needle, timeoutMs) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    if (await page.eval("document.body.innerText.includes(" + JSON.stringify(needle) + ")")) return true;
    await sleep(500);
  }
  return false;
}

async function click(page, needle) {
  return page.eval("(() => { const els = [...document.querySelectorAll('button')]; const el = els.find(e => ((e.textContent||'').includes(" + JSON.stringify(needle) + ") || (e.getAttribute('aria-label')||'').includes(" + JSON.stringify(needle) + "))); if (!el) return false; el.click(); return true; })()");
}

const PANEL = [
  "(() => {",
  "  window.scrollTo(0, 0);",
  "  const cands = [...document.querySelectorAll('section,div')].filter(e => {",
  "    const t = e.textContent || '';",
  "    return t.includes('把这份档案变成可验收的测试') && t.includes('生成验收标准') && e.querySelectorAll('button').length <= 10;",
  "  });",
  "  if (!cands.length) return null;",
  "  const sized = cands.filter(e => { const h = e.getBoundingClientRect().height; return h > 350 && h < 1900; });",
  "  const pool = sized.length ? sized : cands;",
  "  let el = pool[0];",
  "  for (const c of pool) { if (c.getBoundingClientRect().height > el.getBoundingClientRect().height) el = c; }",
  "  const r = el.getBoundingClientRect();",
  "  return { x: Math.max(0, r.left), y: Math.max(0, r.top + window.scrollY), w: r.width, h: r.height };",
  "})()"
].join("\n");

async function shotPanel(page, file, cap) {
  const rect = await page.eval(PANEL);
  if (!rect) { console.log("no panel", file); return; }
  const h = Math.min(rect.h, cap);
  const { data } = await page.send("Page.captureScreenshot", {
    format: "png", fromSurface: true, captureBeyondViewport: true,
    clip: { x: rect.x, y: rect.y, width: rect.w, height: h, scale: 1 },
  });
  fs.writeFileSync(path.join(SHOTS, file), Buffer.from(data, "base64"));
  console.log("saved", file, Math.round(rect.w) + "x" + Math.round(h), "panel h=" + Math.round(rect.h));
}

const chrome = await launchChrome();
try {
  const page = await openPage(SHOTS);
  await page.navigate("http://127.0.0.1:5173");
  await sleep(2000);
  console.log("nav:", await click(page, "审查档案"));
  console.log("rows:", await waitText(page, "份本地档案", 20000));
  await sleep(1000);
  console.log("open:", await click(page, "查看档案"));
  console.log("panel:", await waitText(page, "把这份档案变成可验收的测试", 20000));
  await sleep(1500);
  await shotPanel(page, "ui-acceptance-initial.png", 1300);

  console.log("generate:", await click(page, "生成验收标准"));
  await sleep(5000);
  await shotPanel(page, "ui-acceptance-processing.png", 1300);

  const done = await waitText(page, "已生成", 150000);
  console.log("done:", done);
  await sleep(2500);
  await shotPanel(page, "ui-acceptance-result.png", 1800);
} finally {
  chrome.kill();
}
