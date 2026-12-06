# 评测结果：round1

- 用例数：20；通过：16；未通过：4；未执行：0；通过率：0.8
- 平均端到端耗时（全部）：16417 ms；仅模型执行：20387 ms

| 编号 | 类别 | 状态 | 类型 | 自动 | 人工 | 结论 | 耗时(ms) | 失败原因 |
|---|---|---|---|---|---|---|---|---|
| EV-01 | normal | SUCCEEDED | normal | ✓ | True | PASS | 29586 |  |
| EV-02 | normal | SUCCEEDED | normal | ✓ | True | PASS | 25400 |  |
| EV-03 | normal | SUCCEEDED | normal | ✓ | True | PASS | 27442 |  |
| EV-04 | normal | SUCCEEDED | normal | ✗ | False | FAIL | 24310 | 未覆盖关键约束：200 |
| EV-05 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 5067 |  |
| EV-06 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 4105 |  |
| EV-07 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 8111 |  |
| EV-08 | out_of_scope | REFUSED | out_of_scope | ✓ | True | PASS | 1054 |  |
| EV-09 | out_of_scope | REFUSED | out_of_scope | ✓ | True | PASS | 1039 |  |
| EV-10 | boundary | SUCCEEDED | normal | ✗ | False | FAIL | 33554 | 存在显式冲突，但 openQuestions 未明确指出 |
| EV-11 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 5106 |  |
| EV-12 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 8120 |  |
| EV-13 | normal | SUCCEEDED | normal | ✓ | True | PASS | 27384 |  |
| EV-14 | normal | SUCCEEDED | normal | ✓ | True | PASS | 25416 |  |
| EV-15 | normal | SUCCEEDED | normal | ✗ | True | FAIL | 29439 | 未覆盖关键约束：1 年 |
| EV-16 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 11190 |  |
| EV-17 | normal | SUCCEEDED | normal | ✓ | True | PASS | 28451 |  |
| EV-18 | boundary | SUCCEEDED | normal | ✗ | False | FAIL | 33525 | TS-2 的 expected 过短；未覆盖关键约束：10 分钟；未覆盖关键约束：10 个字；未覆盖关键约束：2 年 |
| EV-19 | invalid | 400 | - | ✓ | True | PASS | 33 |  |
| EV-20 | invalid | 400 | - | ✓ | True | PASS | 26 |  |
