// 为测试包准备三份示例审查档案（正常 / 信息不足 / 超出范围），只在打包时执行一次。
// 用法：node experiments/exp8/seed-package.mjs [baseUrl]
const API = (process.argv[2] || "http://127.0.0.1:8080") + "/api";

const SAMPLES = [
  {
    label: "正常需求（文件上传）",
    text: "用户可以上传 DOCX 或 PDF 格式的需求文档，单个文件不超过 10MB。上传后系统解析正文和内嵌图片，解析时间不超过 60 秒。"
      + "文件超过 10MB 或格式不支持时，页面提示具体原因并拒绝上传。扫描版 PDF 需要调用视觉模型识别，识别失败的页面应在结果中标注未识别范围。",
  },
  {
    label: "信息不足（一句话需求）",
    text: "用户可以上传文件然后得到结果。",
  },
  {
    label: "超出范围（采购付款）",
    text: "帮我采购 20 台服务器，要求报价最低的供应商，并在本周内完成付款审批。服务器到货后由行政部分配给各项目组。",
  },
];

for (const sample of SAMPLES) {
  const res = await fetch(API + "/reviews", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ text: sample.text, mode: "全面审查", promptVersion: "revised" }),
  });
  const data = await res.json();
  if (!res.ok) throw new Error(`${sample.label} 创建失败：${JSON.stringify(data).slice(0, 200)}`);
  console.log(`${sample.label} -> ${data.id}`);
}
console.log("完成：3 份示例档案已写入测试包数据库");