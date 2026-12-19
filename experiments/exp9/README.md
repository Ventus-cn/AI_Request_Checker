# 实验9 评测 Harness 与迭代材料

本目录保存实验9 的测试集、评测脚本、判断规则、配置快照、三版结果与 Trace。报告正文在 实验文档/TEST9/。

## 评测对象
实验8 集成的验收标准生成任务接口：
- POST /api/acceptance/tasks  {"text":"...","promptVersion":"revised","mode":"model"}
- GET  /api/acceptance/tasks/{taskId}

text-only（reviewId 为空）；模型 qwen-plus；temperature 0.2；max-tokens 2000；timeout 60000 ms；max-attempts 3。

## 目录
| 路径 | 说明 |
|---|---|
| testset.json | 20 条用例（正常 8、边界 5、异常 7） |
| checks.py | 外部固定检查，独立于产品 AcceptanceChecker |
| test_checks.py | checks.py 的固定样例测试 |
| run_eval.py | 提交任务、轮询、保存 raw/results/summary |
| rejudge.py | 不重复调用模型，按 judgments.json 重算 |
| collect_traces.py | 按 taskId 收集 backend/logs/acceptance-runs 日志 |
| compare.py | 三版逐用例对比，标记新增通过/仍未通过/回退 |
| aggregate.py | 生成 report_data.json |
| config/ | 基线 Prompt、参数快照（不含密钥） |
| patches/round1.patch, round2.patch | 两轮产品代码改动（git diff de28a89→5b90fd3、5b90fd3→10311a7） |
| verify_same_rules.py | 用最终版 checks.py 重判三版 raw，验证判断尺度未变 |
| results/ | 各 label 的 raw、results.json、summary.md、traces |
| judge-rules.md | 判断规则（基线前冻结） |
| judgments.json | 人工判断 |

## 启动与运行
1. 启动后端（读取 backend/.env.local）：
   cd backend; .\run-local.ps1
2. 冒烟：
   python experiments/exp9/run_eval.py --label smoke --only EV-19,EV-08,EV-01
3. 正式评测：
   python experiments/exp9/run_eval.py --label baseline --timeout 180
   python experiments/exp9/run_eval.py --label round1 --timeout 180
   python experiments/exp9/run_eval.py --label round2 --timeout 180
4. 人工判断后重算：
   python experiments/exp9/rejudge.py --label baseline
5. 收集 Trace：
   python experiments/exp9/collect_traces.py --label baseline
6. 对比与汇总：
   python experiments/exp9/compare.py
   python experiments/exp9/aggregate.py

## 数据初始化与缓存
- 每个 label 前重启后端，确认没有进行中的任务。
- 使用 text-only 任务，不依赖审查档案；任务表为追加式，taskId 隔离。
- 不启用缓存；不使用多轮会话；不调用检索/工具；不执行保存/转人工。
- 重复运行前确认上一条任务已进入终态。

## 三版
| 版本 | 说明 |
|---|---|
| baseline | de28a89（实验8 收尾版本），未改产品代码 |
| round1 | ScopeGuard + Prompt 范围判定 |
| round2 | AcceptanceChecker 冲突/关键约束检查 |

## 说明
- 报告 附录 A 收录 run_eval.py 全文，附录 B 收录 checks.py 全文，与仓库文件一致。
- 三版 results.json 记录 testset 与 checks 的 SHA-256；checks.py 在第二轮前做过一次整理，用最终版重判三版 raw 通过数不变（14/16/19），见 verify_same_rules.py。
- 所有结果来自真实接口；失败按实际记录，不补写。
- 估算费用按 qwen-plus 公开单价：输入 0.0008 元/千 Token，输出 0.002 元/千 Token，仅用于估算。

## 2026-12-16 当前候选说明

- 当前候选版默认模型已切换为 `deepseek-v4.1-flash`；下文 qwen-plus、三版结果与费用估算保留为历史提交证据。
- 候选版已重跑全量 20 条：`candidate-20261216`，自动检查 20/20 通过（16 SUCCEEDED、2 REFUSED、2 条期望 400）；
  稳定性组 `candidate-20261216-stability`（EV-01、EV-13、EV-16 各 3 次）自动检查 9/9 通过。
  证据在 `results/candidate-20261216/`、`results/candidate-20261216-stability/`，自动摘要见各自 `AUTO_SUMMARY.md`。
- 全量评测时因默认验收限流为 10 次/60 秒，后 10 条会被 HTTP 429 截断；评测环境启动后端时设置了
  `SECURITY_ACCEPTANCE_PER_WINDOW=1000`、`SECURITY_REVIEWS_PER_WINDOW=1000`、`SECURITY_AGENT_PER_WINDOW=1000`，
  生产默认值未改。
- **人工判定未填写**：`judgments.json` 还没有 `candidate-20261216` 的人工结论，因此 `run_eval.py` 的最终
  `state` 对模型用例仍为 NOT_EXECUTED、summary 的 passRate 不代表自动通过率；人工判分需按 `judge-rules.md` 补签。

### candidate-20261216b（人工判分后的修复版）

- 依据 `实验9人工判分与实验8第二轮AI辅助走查记录-2026-12-16.md` 修复了非数值功能覆盖（EV-10）与
  硬冲突守卫（EV-12/EV-16），并补充日期示例标记；详见项目根目录
  `修复记录-2026-12-16-实验9复判修复.md`。
- 全量自动检查 20/20 通过，稳定性组 9/9 通过；结果在 `results/candidate-20261216b/` 与
  `results/candidate-20261216b-stability/`，自动摘要为各目录 `AUTO_SUMMARY.md`。
- `judgments.json` 目前只有旧标签 `candidate-20261216` 的 16/20 人工复核记录；新标签 `candidate-20261216b`
  需独立评审者按同一规则复核并填写，运行 `rejudge.py --label candidate-20261216b`。
- 注意：旧人工记录中 EV-18 的未通过理由提到“管理员删除任意档案”，但 `testset.json` 的 EV-18 输入
  并不包含该条款；建议评审者核对原始输入后再判。
