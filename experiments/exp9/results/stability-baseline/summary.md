# 评测结果：stability-baseline

- 用例数：9；通过：0；未通过：0；未执行：9；通过率：0.0
- 平均端到端耗时（全部）：16620 ms；仅模型执行：24420 ms
- Token：15629；模型调用次数：8；估算费用：¥0.0201

| 编号 | 类别 | 状态 | 类型 | 自动 | 人工 | 结论 | 耗时(ms) | 失败原因 |
|---|---|---|---|---|---|---|---|---|
| EV-01#1 | normal | SUCCEEDED | normal | ✓ | 待填 | NOT_EXECUTED | 25250 |  |
| EV-01#2 | normal | SUCCEEDED | normal | ✓ | 待填 | NOT_EXECUTED | 64640 |  |
| EV-01#3 | normal | SUCCEEDED | normal | ✓ | 待填 | NOT_EXECUTED | 28324 |  |
| EV-13#1 | normal | REFUSED | out_of_scope | ✗ | 待填 | NOT_EXECUTED | 1012 | 状态 REFUSED，期望 SUCCEEDED；类型 out_of_scope 不在 ['normal'] |
| EV-13#2 | normal | REFUSED | out_of_scope | ✗ | 待填 | NOT_EXECUTED | 1036 | 状态 REFUSED，期望 SUCCEEDED；类型 out_of_scope 不在 ['normal'] |
| EV-13#3 | normal | REFUSED | out_of_scope | ✗ | 待填 | NOT_EXECUTED | 1011 | 状态 REFUSED，期望 SUCCEEDED；类型 out_of_scope 不在 ['normal'] |
| EV-16#1 | boundary | SUCCEEDED | insufficient | ✓ | 待填 | NOT_EXECUTED | 11082 |  |
| EV-16#2 | boundary | SUCCEEDED | insufficient | ✓ | 待填 | NOT_EXECUTED | 9121 |  |
| EV-16#3 | boundary | SUCCEEDED | insufficient | ✗ | 待填 | NOT_EXECUTED | 8108 | 存在显式冲突，但 openQuestions 未明确指出 |
