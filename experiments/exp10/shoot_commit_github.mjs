import fs from "node:fs";
import path from "node:path";
import { spawn } from "node:child_process";
import { openPage, ROOT, CHROME, PORT, sleep } from "../exp8/lib/cdp.mjs";

const SHOTS = path.join(ROOT, "实验文档", "TEST10", "截图");
const profile = path.join(ROOT, ".chrome-profile-gh");
fs.rmSync(profile, { recursive: true, force: true });
const chrome = spawn(CHROME, [
  "--headless=new", "--disable-gpu", "--hide-scrollbars", "--mute-audio",
  "--no-first-run", "--no-default-browser-check", "--disable-extensions",
  "--no-proxy-server", "--remote-allow-origins=*", "--remote-debugging-port=" + PORT,
  "--user-data-dir=" + profile, "--window-size=1600,1400", "about:blank",
], { stdio: "ignore" });

try {
  for (let i = 0; i < 80; i++) {
    try { const r = await fetch("http://127.0.0.1:" + PORT + "/json/version"); if (r.ok) break; } catch { }
    await sleep(250);
  }
  const page = await openPage(SHOTS);
  await page.send("Emulation.setDeviceMetricsOverride", { width: 1600, height: 1400, deviceScaleFactor: 1, mobile: false });
  await page.navigate("https://github.com/Ventus-cn/AI_Request_Checker/commits/main");
  let rows = 0;
  for (let i = 0; i < 50; i++) {
    rows = await page.eval("document.querySelectorAll('[data-testid=commit-row-item], li.Box-row').length");
    if (rows >= 4) break;
    await sleep(700);
  }
  console.log("rows:", rows, "title:", await page.eval("document.title"));
  console.log("body:", (await page.eval("document.body.innerText")).slice(0, 200).replace(/\n/g, " "));
  if (!rows) throw new Error("没有提交行");
  await sleep(1000);
  const geo = await page.eval(`(() => {
    const rows = [...document.querySelectorAll('[data-testid=commit-row-item], li.Box-row')];
    const pick = rows.slice(0, 6);
    const last = pick[pick.length - 1].getBoundingClientRect();
    const bottom = last.bottom + window.scrollY;
    return { bottom: Math.round(bottom), n: rows.length };
  })()`);
  const height = Math.ceil(Math.min(geo.bottom + 30, 1450));
  await page.send("Emulation.setDeviceMetricsOverride", { width: 1600, height: height + 40, deviceScaleFactor: 1, mobile: false });
  await sleep(600);
  const { data } = await page.send("Page.captureScreenshot", {
    format: "png", fromSurface: true, captureBeyondViewport: true,
    clip: { x: 0, y: 0, width: 1600, height, scale: 1 },
  });
  const out = path.join(SHOTS, "图3-6-提交记录.png");
  fs.writeFileSync(out, Buffer.from(data, "base64"));
  console.log("saved", fs.statSync(out).size, "1600x" + height);
} finally {
  chrome.kill();
  fs.rmSync(profile, { recursive: true, force: true });
}
