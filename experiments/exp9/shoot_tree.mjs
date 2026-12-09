import fs from "node:fs";
import path from "node:path";
import { spawn } from "node:child_process";
import { openPage, sleep, ROOT, CHROME, PORT } from "../exp8/lib/cdp.mjs";
const SHOTS = path.join(ROOT, "experiments", "exp9", "shots_tmp");
fs.mkdirSync(SHOTS, { recursive: true });
const profile = path.join(ROOT, "experiments", "exp9", ".chrome-shot");
fs.rmSync(profile, { recursive: true, force: true });
const chrome = spawn(CHROME, ["--headless=new","--disable-gpu","--hide-scrollbars","--no-first-run","--no-default-browser-check","--disable-extensions","--allow-file-access-from-files","--remote-allow-origins=*",`--remote-debugging-port=${PORT}`,`--user-data-dir=${profile}`,"--window-size=1640,1000","about:blank"], { stdio: "ignore" });
try {
  for (let i = 0; i < 80; i++) { try { const r = await fetch(`http://127.0.0.1:${PORT}/json/version`); if (r.ok) break; } catch {} await sleep(250); }
  const page = await openPage(SHOTS);
  const url = "file:///" + path.join(ROOT, "experiments", "exp9", "treeview.html").replace(/\\/g, "/");
  await page.send("Emulation.setDeviceMetricsOverride", { width: 1600, height: 1000, deviceScaleFactor: 1, mobile: false });
  await page.navigate(url);
  await sleep(900);
  const h = await page.eval("Math.ceil(document.body.getBoundingClientRect().height)");
  console.log("content height:", h);
  await page.send("Emulation.setDeviceMetricsOverride", { width: 1600, height: h, deviceScaleFactor: 1, mobile: false });
  await sleep(400);
  const { data } = await page.send("Page.captureScreenshot", { format: "png", fromSurface: true, captureBeyondViewport: true, clip: { x: 0, y: 0, width: 1600, height: h, scale: 1 } });
  const out = path.join(SHOTS, "tree.png");
  fs.writeFileSync(out, Buffer.from(data, "base64"));
  console.log("saved", fs.statSync(out).size, `1600x${h}`);
} finally { chrome.kill(); }
