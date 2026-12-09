import fs from "node:fs";
import path from "node:path";
import { launchChrome, openPage, ROOT, sleep } from "../exp8/lib/cdp.mjs";

const FIG = path.join(ROOT, "实验文档", "TEST10", "图");
const SHOTS = path.join(ROOT, "实验文档", "TEST10", "截图");
const chrome = await launchChrome();
try {
  const page = await openPage(SHOTS);
  await page.send("Emulation.setDeviceMetricsOverride", { width: 1200, height: 1360, deviceScaleFactor: 2, mobile: false });
  await page.navigate("file:///" + path.join(FIG, "审查时序图.html").replaceAll("\\", "/"));
  for (let i = 0; i < 60; i++) {
    const ok = await page.eval("!!document.querySelector('#c svg, #c canvas')");
    if (ok) break;
    await sleep(500);
  }
  await sleep(1500);
  const info = await page.eval("(() => { const s = document.querySelector('#c svg'); return s ? s.getBoundingClientRect().height : -1; })()");
  console.log("svg height:", info);
  const { data } = await page.send("Page.captureScreenshot", { format: "png", fromSurface: true, captureBeyondViewport: false });
  fs.writeFileSync(path.join(SHOTS, "图3-1-数据流与信任边界.png"), Buffer.from(data, "base64"));
  console.log("saved 图3-1", fs.statSync(path.join(SHOTS, "图3-1-数据流与信任边界.png")).size);
} finally {
  chrome.kill();
}
