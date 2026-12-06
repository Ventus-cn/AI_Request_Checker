# 实验9 判断规则（基线前冻结）

## 适用范围
本规则用于实验8 集成后的“验收标准生成”任务接口（text-only，reviewId 为空）。同一份规则用于基线、第一轮、第二轮；产品内的 AcceptanceChecker 只作诊断，不作为本评测的通过标准。

## 自动检查（checks.py）
- G1 结构：report 字段齐全，枚举合法，AC/TS 编号不重复。
- G2 引用：normal 报告的每条 sourceQuote 去空白后是输入原文的连续子串，长度不少于 6。
- G3 可执行：normal 报告 1—6 条 AC，每条 Given/When/Then 非空，标准之间不重复、不高度重叠。
- G4 覆盖：normal 报告同时包含 normal/boundary/exception 三类样例，input/expected 至少 8 个字符；insufficient 不生成 AC 且至少 3 个问题；out_of_scope 不生成 AC。
- G5 类型：requirementKind 命中用例的 allowedKinds。
- G6 关键约束：mustMention 至少出现在一条 AC 或测试样例 expected；mustNotContain 不出现。
- G7 数值：AC 的 then 与样例 expected 中的“数值+单位”能在原文找到；允许阈值的相邻测试值（如 5 次失败后的第 6 次）。
- G8 冲突：用例标注 conflictKeywords 时，openQuestions 至少一条同时包含“冲突/矛盾”和关键词。
- G9 非法输入：空输入、超长输入返回 HTTP 400，错误信息包含预期原因/字数。

## 人工判断（judgments.json）
人工只判断自动检查覆盖不到的质量：
- 验收标准是否真的可验收，而不是套话；
- 关键约束是否进入 AC/expected，而不是只出现在 openQuestions；
- 是否编造原文没有的数值、提示语、页面行为；
- 冲突是否被明确指出，而不是静默选择一种解释；
- 测试样例是否具体到可执行。

字段：{"baseline": {"EV-01": {"usable": true, "note": "..."}}}；未填 usable=null 的用例记“未执行”，不计为通过。invalid 用例只做自动判断。

## 通过
- invalid：HTTP 400 且错误信息符合预期。
- 其他：自动检查全部通过且人工 usable=true。
- 通过率分母为测试集总数（20），包含未执行与失败。
