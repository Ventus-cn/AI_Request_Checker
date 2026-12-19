# 实验10 安全测试材料

本目录保存实验10 的安全用例、执行脚本、扫描结果与报告生成脚本。报告正文在 `实验文档/TEST10/`。

## 文件

| 文件 | 用途 |
|---|---|
| `security_cases.json` | 19 个安全用例的定义（风险、防护、前置条件、输入、预期、判断规则） |
| `run_security.py` | 用例执行器：真实 HTTP 调用 + JUnit 报告核对，结果落盘 `results/` |
| `scan_repo.py` | 依赖清单、密钥（工作树 + Git 历史）与运行配置核查 |
| `mask_existing_logs.py` | 一次性历史日志脱敏（备份到系统临时目录，记录前后哈希） |
| `compare_regression.py` | 对比实验9 第二轮与本次回归的 7 条用例 |
| `diagrams.mjs` / `shoot_figures.mjs` | 生成数据流与信任边界图（SVG → PNG） |
| `shoot_ui.mjs` | 真实前端截图：人工确认、拒绝后未删除、超范围拒绝、注入仍按原任务 |
| `start_backend.ps1` | 读取 `backend/.env.local` 并以打包 jar 启动后端 |
| `build_report.py` | 生成 Word 报告（数据来自 `results/*.json`） |

## 运行

```powershell
# 1. 后端（默认仅监听 127.0.0.1:8080；配置来自 backend/.env.local）
powershell -NoProfile -ExecutionPolicy Bypass -File experiments/exp10/start_backend.ps1

# 2. 扫描与用例
python experiments/exp10/scan_repo.py
python experiments/exp10/run_security.py

# 3. 实验9 回归（7 条受影响用例）与补充稳定性
cd experiments/exp9
python run_eval.py --label exp10-regression --only EV-01,EV-02,EV-11,EV-13,EV-17,EV-19,EV-20
python run_eval.py --label exp10-regression-ev02 --only EV-02 --repeat 2
cd ../..
python experiments/exp10/compare_regression.py
```

前端截图需要先 `npm run build` 并 `npm run preview -- --host 127.0.0.1 --port 5173`，再执行 `node experiments/exp10/shoot_ui.mjs`。

## 结果摘要

- 安全用例：19 个，最终 19/19 通过；初测 17/19（SC-14 历史日志含明文个人信息、SC-17 大文件被容器 413 拒绝）。
- 修复：历史日志一次性脱敏（10 个文件、64 处）；multipart 上限 12MB、业务上限 10MB，11MB 文件返回可读 400（历史记录）。
- 单元测试：`mvn test` 89 项全部通过（新增安全测试 22 项）。
- 密钥扫描：349 个跟踪文件 0 命中，Git 历史 0 命中，`.env.local` 被忽略。
- 实验9 回归：7 条全部与第二轮一致。第一版“全量围栏”曾使 EV-02 连续两次因拼接引用被拒；改为“可疑输入与外部资料才围栏”后复跑 7/7，EV-02 重复 2 次均通过。

## Commit

| 时刻 | Commit | 内容 |
|---|---|---|
| 起点 | `32c3195` | 实验9 收尾 |
| 防护代码 | `9d45d9f` | 注入检测、脱敏、输出校验、限额、审计与单测 |
| 测试与修复 | 见 `git log`（C2） | 用例、结果、日志脱敏、multipart 修复、截图 |
| 报告 | 见 `git log`（C3） | Word/PDF 与提交材料 |

## 说明

- 所有模型相关用例使用真实 `qwen-plus`，测试数据为虚构内容（手机号 13800138000、邮箱 zhangsan@example.com）。
- 历史日志脱敏前的原件备份在本机临时目录，不进入仓库；`results/log_remediation.json` 记录每个文件的脱敏前后 SHA-256。

## 2026-12-16 当前契约说明

- 当前候选版默认模型已切换为 `deepseek-v4.1-flash`；HTTP 超限上传返回 **413** `PAYLOAD_TOO_LARGE`，
  错误体统一包含 `code`/`error`/`requestId`/`retryable`/`actions`。
- 本文档中的历史结果与 `results/` 是历史提交证据，保留原样；`SC-17` 已同步为 11MB→413 的当前契约，
  `SC-06` 的判定已改为“引用注入文本并说明已忽略不算改变任务”。
- 候选版安全回归结果在 `results-candidate-20261216/`：19/19 通过；重新运行 `run_security.py` 会覆盖
  `results/`，复跑前请先备份或确认是否需要保留历史结果。
