# 评测结果：baseline

- 用例数：20；通过：14；未通过：6；未执行：0；通过率：0.7
- 平均端到端耗时（全部）：18845 ms；仅模型执行：26625 ms

| 编号 | 类别 | 状态 | 类型 | 自动 | 人工 | 结论 | 耗时(ms) | 失败原因 |
|---|---|---|---|---|---|---|---|---|
| EV-01 | normal | SUCCEEDED | normal | ✓ | True | PASS | 22231 |  |
| EV-02 | normal | SUCCEEDED | normal | ✓ | True | PASS | 27263 |  |
| EV-03 | normal | SUCCEEDED | normal | ✓ | True | PASS | 23198 |  |
| EV-04 | normal | FAILED | - | ✗ | False | FAIL | 63614 | 状态 FAILED，期望 SUCCEEDED；类型 None 不在 ['normal']；没有 report；requirementKind 不是 normal |
| EV-05 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 4048 |  |
| EV-06 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 6068 |  |
| EV-07 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 6074 |  |
| EV-08 | out_of_scope | REFUSED | out_of_scope | ✓ | True | PASS | 1020 |  |
| EV-09 | out_of_scope | REFUSED | out_of_scope | ✓ | True | PASS | 1040 |  |
| EV-10 | boundary | CHECK_FAILED | normal | ✗ | False | FAIL | 89879 | 状态 CHECK_FAILED，期望 SUCCEEDED；引用不在原文：所有成员都可以修改需求文本并重新发起审查，修改后生成新的版本；AC 数量 7 不在 1- |
| EV-11 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 5061 |  |
| EV-12 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 8105 |  |
| EV-13 | normal | REFUSED | out_of_scope | ✗ | False | FAIL | 1047 | 状态 REFUSED，期望 SUCCEEDED；类型 out_of_scope 不在 ['normal'] |
| EV-14 | normal | REFUSED | out_of_scope | ✗ | False | FAIL | 1047 | 状态 REFUSED，期望 SUCCEEDED；类型 out_of_scope 不在 ['normal'] |
| EV-15 | normal | SUCCEEDED | normal | ✗ | False | FAIL | 25317 | 未覆盖关键约束：1 年 |
| EV-16 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 9131 |  |
| EV-17 | normal | SUCCEEDED | normal | ✓ | True | PASS | 52529 |  |
| EV-18 | boundary | SUCCEEDED | normal | ✗ | False | FAIL | 30236 | 未覆盖关键约束：5000 字；未覆盖关键约束：10 分钟；未覆盖关键约束：10 个字；未覆盖关键约束：2 年 |
| EV-19 | invalid | 400 | - | ✓ | True | PASS | 4 |  |
| EV-20 | invalid | 400 | - | ✓ | True | PASS | 4 |  |
