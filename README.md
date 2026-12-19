# AI 需求歧义审查器

面向课程作业的需求质量审查原型：粘贴需求或上传 Word/PDF，生成带原文引用、风险等级、待确认问题和可测试验收标准的结构化报告。

## 项目结构

- `frontend/`：Vue 3 + Vite + TypeScript + Element Plus 前端
- `backend/`：Spring Boot 3 + Java 17 REST 后端，负责文档解析、AI 调用和 H2 历史记录
- `需求文档/`：需求规格书与软件设计说明书
- `测试样例/`：6 份需求文档样例，用于演示与实验验证
- `实验文档/`：实验2～实验8 的最终报告（docx / pdf）、运行说明、截图与运行日志
- `experiments/`：实验7、8 的评测脚本、测试集与原始结果
- `启动项目.bat`、`启动项目.ps1`、`停止项目.bat`、`停止项目.ps1`：Windows 一键启动与停止脚本

## 环境要求

- Node.js 20+（Node 18+ 通常也可运行）
- Java 17+
- Maven 3.9+，或使用 `backend/run-local.ps1` 自动寻找本机 Maven

## 启动

### 一键启动（Windows）

在项目根目录双击 `启动项目.bat`。启动器严格按下面的顺序执行，**后端确认就绪之前不会启动前端**：

1. 启动后端（Spring Boot，端口 8080），并轮询 `http://127.0.0.1:8080/api/reviews`；该接口返回 HTTP 200 的 JSON 数组（也就是前端打开后立刻会调用的接口）才算就绪；
2. 后端就绪后才启动前端（Vite，端口 5173），并等待 `http://127.0.0.1:5173/` 返回项目首页；
3. 最后自动打开浏览器进入 `http://localhost:5173`。

- 后端、前端都在后台运行，日志和 PID 文件在 `.runtime/` 下（`backend.out.log`、`backend.err.log`、`frontend.out.log`、`frontend.err.log`）；关闭启动窗口不会停止服务。
- 关闭服务：双击根目录的 `停止项目.bat`（或运行 `停止项目.ps1`）。
- 端口上已有本项目的后端 / 前端在运行时，启动器会复用它们，不会重复启动。
- 如果 8080 或 5173 被其他程序占用，启动器会提示并中止，不会继续启动前端；后端启动失败或等待超时同样不会启动前端。默认最多等待后端 240 秒、前端 60 秒（`启动项目.ps1 -BackendTimeoutSec 300` 可调整）。
- 首次运行若缺少 `frontend/node_modules`，启动器会自动执行 `npm install`。

### 后端

```powershell
cd backend
# Windows：自动寻找 PATH 或 Maven 缓存中的 Maven
.\run-local.ps1
# 或使用本机 Maven
mvn spring-boot:run
```

默认监听 `http://localhost:8080`，API 前缀为 `/api`。首次构建需要访问 Maven Central 下载依赖；如果网络受限，请配置 Maven 镜像后重试。

### 前端

```powershell
cd frontend
npm install
npm run dev
```

默认打开 `http://localhost:5173`。可通过 `frontend/.env` 设置 `VITE_API_BASE_URL=http://localhost:8080/api`。

## 模型配置与 Mock 模式

默认模型是 **`deepseek-v4.1-flash`**（OpenAI 兼容通道）。复制 `backend/.env.example`
到 `backend/.env.local`，或在启动前设置环境变量：

```powershell
$env:AI_MODE="mock"
$env:AI_API_KEY=""
```

默认即为 Mock 模式，不需要 API Key，适合演示完整流程。接入真实模型时：

```powershell
$env:AI_MODE="qwen"
$env:AI_API_KEY="你的APIKey"
$env:AI_MODEL="deepseek-v4.1-flash"
$env:AI_BASE_URL="https://maas.qianwenaiapi.com/compatible-mode/v1/chat/completions"
$env:AI_THINKING="false"
```

`AI_MODE=qwen` 只是“调用真实模型”的开关名，模型由 `AI_MODEL` 决定，同一通道也可换成
`qwen-plus`、`glm-5.4` 等账号可用模型。旧变量名 `DASHSCOPE_API_KEY` / `QWEN_MODEL` /
`QWEN_URL` 仍然兼容。API Key 只在后端使用，不会传给浏览器。

`deepseek-v4.1-flash` 默认开启思考链（`reasoning_content`）。`AI_THINKING=false`
会显式关闭思考，让 `content` 直接是答案，也避免 `max_tokens` 被推理 token 占满而返回空正文；
需要更强推理时设为 `true`，同时留意响应变慢与截断风险。模型返回要求为固定 JSON，
后端会清理 markdown 代码围栏、校验字段，空正文或截断会按 502 明确报错，不会当成成功结果保存。

### Token 消耗显示

所有调用模型的生成结果都会显示本次步骤的 Token 消耗（输入 / 输出 / 合计），方便核对花销：

- 审查报告与追问版本：标题行显示本次生成的 Token；校验失败后的修复调用合并计入并标注模型调用次数。
- 验收标准：文本生成与所选档案任务显示 Token / 调用次数；保存到档案后也保留本次用量。
- 档案分析助手：每轮回答下方显示本轮所有模型调用累计的 Token 与调用次数。
- 图片识别：上传结果和报告来源信息中显示内嵌图片 / PDF 页面识别的合计 Token。
- 未调用模型的规则 / Mock 结果显示 0；更早生成、当时未记录用量的历史报告显示“历史未记录”。

## 使用流程

1. 进入审查页，粘贴需求或选择 `.docx` / `.pdf`。
2. 上传后等待正文解析及图片识别完成。界面显示文件卡片、字数和识别范围，并给出**可编辑的正文框**：
   可以直接修正识别错误，修改后的正文就是审查与引用的依据；点“恢复识别原文”可还原。
3. 选择审查模式并点击“开始审查”。上传本身不会自动建档。
4. 在结果页筛选问题类型，查看引用、缺失条件、待确认问题、验收标准和返工风险。
5. 使用追问输入框继续询问，或返回编辑需求后重新审查。每条追问都会生成新版本。
6. 结果页顶部有版本轨迹：显示每一版的序号和生成时间，点任意历史版本可**只读回看**该版报告与档案原文；
   修复前保存的旧报告没有独立生成时间，会明确标为“历史时间未知”。
7. 点击“导出 PDF”下载当前版本的完整报告；历史记录仍可查看、追问和删除。
8. 验收标准入口集中在左侧「验收标准」页：页面会列出档案库里的全部档案，点选一份档案后
   即可用该档案原文生成验收标准与测试样例；生成后可编辑并保存回该档案。审查报告页不再显示
   验收标准生成模块。审查档案每一行的快捷入口也会进入验收标准页并选中对应档案。

## API 概览

- `POST /api/reviews`：审查文本，JSON `{ "text": "...", "mode": "全面审查", "promptVersion": "revised" }`；`promptVersion` 可选 `original` 或 `revised`，用于同一问题的 Prompt 对比实验。
- `POST /api/reviews/upload`：上传 `.docx` / `.pdf`，解析并返回正文、图像识别结果、文件信息和未识别范围
- `POST /api/reviews/{id}/follow-up`：追问，JSON `{ "question": "..." }`；正文、当前报告、问题分字段传给模型，引用只与档案原文核验
- `POST /api/agent/runs`：档案分析 Agent，JSON `{ "question": "..." }`；返回 `taskId`、`status`、`answer`、`steps[]`、`model`
- `POST /api/agent/runs/{taskId}/confirm`：确认或拒绝写操作，JSON `{ "approved": true }`
- `GET /api/reviews`：历史列表
- `GET /api/reviews/{id}`：详情及版本（`currentVersion`、`versions[].versionLabel/generatedAt/timeKnown`、`report.modelInfo`）
- `DELETE /api/reviews/{id}`：删除历史
- `POST /api/acceptance/runs`：同步生成验收标准与测试样例；响应 `checks.constraints[]` 给出每条来源约束是否被覆盖及覆盖它的 AC/TS 编号
- `POST /api/acceptance/tasks`：异步生成任务（集成入口），同样返回 `checks.constraints[]`

### 错误约定

所有接口的错误体统一为 `{ "code": "...", "error": "...", "requestId": "...", "retryable": true|false, "actions": [...] }`，
并带响应头 `X-Request-Id`。状态码：参数错误 400、上传超限 413、记录/任务不存在 404、
并发冲突 409、持久化失败 500、外部模型失败或输出不合约定 502、请求过频 429。
错误消息经过脱敏，不含密钥、模型原始正文、数据库地址或本机路径。
审查、追问、上传、验收、验收任务与 Agent 控制器的错误都经同一个全局处理器输出，不再各自拼错误格式。

### 生成来源、版本与一致性

- 每份审查报告都保存 `modelInfo`：`source`（`model` / `rule` / `mock` / `mock_followup`）、
  `sourceLabel`、`aiMode`、`model`、`provider`（只记主机名）、`modelCalled`、`reason`。
  规则守卫或 Mock 报告 `modelCalled=false`，不会声称使用了某个模型；
  修复前保存的旧报告没有这个字段，界面与 PDF 显示“生成来源：历史未知”。
- 同一档案的追问、删除与验收标准保存共用同一组固定 64 个分段锁：追问的模型调用在锁外，
  “重新读取 → 追加版本 → 保存”在锁内；删除在锁内执行。删除先完成时追问返回 404，
  已删除档案不会复活；两个并发追问都会保留；锁表不随档案数量增长。
- 追问的模型调用失败或输出校验失败时，旧报告和版本列表保持不变。

### 验收生成长约束与来源约束清单

- 验收生成输入上限 100000 字：恰好 100000 字受理，100001 字在任务创建前返回 400 `INPUT_INVALID`。
- 所有模型调用的输出上限默认 16384 tokens（`MODEL_MAX_TOKENS` 可调，验收另可用 `ACCEPTANCE_MAX_TOKENS` 覆盖）。过小会在长需求的覆盖修复时截断 JSON 并报 `OUTPUT_INVALID`。
- 修订版（`revised`）会在需求原文后附加程序提取的“来源约束清单”：
  每个“数字+单位”（如 `10000行`、`10个字`、`6位`）及其所在句都会交给模型，
  提示模型在 1-6 条验收标准内合并覆盖，不得改写数值、单位或条件。
- `AcceptanceChecker` 按同一条验收标准或同一条测试样例的 `expected` 核验覆盖：
  数字与单位必须在同一条中，另外要求来源句窗口内的上下文关键词与条件/否定表达存在。
  数字只出现在无关标准、只写进 summary/limits，都会被判为未覆盖并进入修复。
- 检查结果 `checks.constraints[]` 逐条给出 `token`、`clause`、`covered`、`coveredBy`；
  界面“来源约束清单”显示覆盖数量与被哪条 AC/TS 覆盖。
- **关键功能来源句清单**（`checks.features[]`）：除数字外，程序还从原文提取权限、删除/注销、
  关闭、通知、导出、邀请成员、角色限定、条件/否定表达等功能句（跳过已由数字约束覆盖的句子），
  要求每个功能点出现在同一条验收标准的 `then` 或同一条样例的 `expected` 中；
  只写在 openQuestions、summary 或 limits 不算覆盖。界面显示“关键功能约束清单”。
- **硬冲突守卫**：原文同时出现“任意大小文件”与“不超过 N MB/GB/KB”，或出现“0 字节/0 秒”等
  不可实现限制时，修订版直接返回 `requirementKind=insufficient`：不生成验收标准与测试样例，
  在 openQuestions 中写出冲突双方并等待确认，不调用模型（`model=conflict-guard`）。
  只读成员与所有成员权限冲突不会被单独拦截为无 AC 报告，而是在生成其他标准的同时放进 openQuestions。
- 测试样例中原文没有的日期，会在 `limits` 自动标注“示例测试数据，执行时替换”，
  不得当作确定业务规则。
  **说明**：这是确定性规则检查，条件与否定表达的同义改写仍需人工核对，不能替代语义评审。

### 检索（RAG）说明

内置知识库是**关键词重叠检索**，不是向量检索：`method` 为 `keyword_overlap`，
`score = 命中词项数 × 3`，只返回得分大于 0 的片段，因此 `threshold` 为 `null`
（没有 0~1 的余弦阈值）。报告会同时给出命中片段编号与算法说明，便于核对引用来源。

## 档案分析 Agent（实验6）

侧边栏「档案分析」用自然语言查询审查档案。Agent 只能调用 5 个白名单工具：
`list_reviews`、`compute_risk_stats`、`get_review_detail`、`search_knowledge`（只读）和
`delete_review`（写操作，必须人工确认）。工具名、参数 Schema、最大步数、模型/工具超时、
总时限和回答中的统计数字校验全部由程序执行；每次运行写入
`backend/logs/agent-runs/<taskId>.jsonl`。运行与配置细节见 `实验文档/TEST6/运行说明.md`。

`get_review_detail` 支持用 `page` / `pageSize` 分页读取某份档案的完整问题字段（原文引用、解释、
缺失条件、待确认问题、验收标准、相关角色与返工风险）。用户要求列出全部问题并给出整改建议时，
助手会读完所有页，再逐条输出每个 `issue.id` 和一条“建议：”开头的可执行建议；程序会校验是否读全、
是否列出全部编号、是否每条都有建议。

## 验证

前端执行 `npm run build`，包含 `vue-tsc -b` TypeScript 检查。后端执行 `mvn test`，
当前 169 项通过（含档案并发一致性、数字/功能来源约束、硬冲突守卫、模型来源元数据、错误状态码等）；
测试使用临时内存数据库，不修改本地历史档案。当前原型使用 H2 文件数据库，数据保存在后端运行目录的 `data/` 下。

## 当前限制

- 文档最大 50 MB，正文与图片识别转录合计不超过 100000 个字符；超过时明确拒绝，不截断。
- Word 支持正文、表格、页眉页脚和可解码的内嵌位图；原生形状、SmartArt、图表及 EMF/WMF/SVG 等对象建议先导出 PDF 再上传。
- PDF 逐页渲染后交给视觉模型，可覆盖扫描页、矢量 UML、流程图和内嵌图片。默认最多识别前 100 页或前 100 张 Word 图片，超过部分会明确提示（`VISION_MAX_UNITS` 可调）。
- 视觉模型可能误读低清晰度图片、复杂关系和箭头方向，需要核对原图；未识别范围会保留在页面、档案和导出的报告中。
- 原始 Word/PDF 二进制文件不会作为附件永久存入档案，档案保存来源文件名、正文、图像转录和识别提示。
- Mock 报告用于演示流程，不替代真实模型判断。
- 未实现登录、多用户隔离、协作、支付和 MCP。
- 生产环境应增加文件大小/内容安全扫描、鉴权、限流和更严格的模型输出校验。

## 图片 / UML 识别配置

`backend/run-local.ps1` 会读取 `backend/.env.local`。`deepseek-v4.1-flash` 同时支持文本与图片输入，
视觉通道默认就复用它；如果改用其他多模态模型，只需覆盖 `VISION_MODEL`：

```dotenv
AI_MODE=qwen
AI_API_KEY=你的APIKey
AI_MODEL=deepseek-v4.1-flash
AI_BASE_URL=https://maas.qianwenaiapi.com/compatible-mode/v1/chat/completions
AI_THINKING=false
VISION_ENABLED=true
VISION_MODEL=deepseek-v4.1-flash
VISION_MAX_UNITS=30
```

修改后重启后端。`deepseek-v4.1-flash` 本身支持图片输入，因此文本与视觉可以共用一个模型；
如果账号改用其他多模态模型，把 `VISION_MODEL` 换成可用名称即可，视觉接口地址默认复用 `AI_BASE_URL`
（也可单独设置 `VISION_URL`）。账号必须有该模型的调用权限和可用额度。Word 图片或 PDF 页面的渲染图
会发送到该视觉接口，识别需要额外时间并产生相应模型费用。Mock 模式不会调用视觉接口，也不会伪造图片识别结果。
未配置视觉通道或识别失败时，含正文的文档仍可审查，但会明确提示遗漏范围；纯扫描件或纯图片文档无法识别时拒绝审查。
旧版 `.doc` 请先另存为 `.docx`。

## PDF 中文字体与接口

Windows 自动寻找系统黑体或仿宋字体，无需额外配置。部署到其他机器若找不到中文字体，请设置 `PDF_FONT_PATH` 为支持中文、可嵌入的 TTF 字体文件的绝对路径，然后重启后端。字体由 PDFBox 嵌入报告，阅读端不需要安装该字体。报告导出不调用模型。

`GET /api/reviews/{id}/report.pdf` 下载当前完整报告，包含全部发现项、证据、验收标准、检索来源、审查输入和文档识别范围，不受页面筛选影响。

## 新功能验证

- `frontend/`：`npm run build`，包含 TypeScript 检查。
- `backend/`：`mvn test`，覆盖 Word 表格和图片、扫描 PDF、视觉不可用 / 失败 / 数量限制、长文档拒绝、中文多页 PDF，以及档案保存、追问和 PDF 下载接口。测试使用临时内存数据库，不修改本地历史档案。PDF 测试需要本机可用的中文 TTF 字体；生成的视觉检查样例位于 `backend/target/test-artifacts/report.pdf`。
