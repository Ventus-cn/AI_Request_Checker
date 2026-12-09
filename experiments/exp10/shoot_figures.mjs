// 把实验10 的数据流 SVG 渲染为报告用 PNG
import fs from "node:fs";
import path from "node:path";
import { launchChrome, openPage, ROOT, sleep } from "../exp8/lib/cdp.mjs";

const FIG = path.join(ROOT, "实验文档", "TEST10", "图");
const SHOTS = path.join(ROOT, "实验文档", "TEST10", "截图");

const chrome = await launchChrome();
try {
  const page = await openPage(SHOTS);
  await page.send("Emulation.setDeviceMetricsOverride", { width: 1640, height: 1290, deviceScaleFactor: 1, mobile: false });
  await page.navigate("file:///" + path.join(FIG, "数据流与信任边界.svg").replaceAll("\\", "/"));
  await sleep(900);
  const { data } = await page.send("Page.captureScreenshot", { format: "png", fromSurface: true, captureBeyondViewport: false });
  fs.writeFileSync(path.join(SHOTS, "图3-1-数据流与信任边界.png"), Buffer.from(data, "base64"));
  console.log("saved 图3-1-数据流与信任边界.png");
} finally {
  chrome.kill();
}
