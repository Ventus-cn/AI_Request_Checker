# 评测结果：round2

- 用例数：20；通过：19；未通过：1；未执行：0；通过率：0.95
- 平均端到端耗时（全部）：26411 ms；仅模型执行：32886 ms

| 编号 | 类别 | 状态 | 类型 | 自动 | 人工 | 结论 | 耗时(ms) | 失败原因 |
|---|---|---|---|---|---|---|---|---|
| EV-01 | normal | SUCCEEDED | normal | ✓ | True | PASS | 29600 |  |
| EV-02 | normal | SUCCEEDED | normal | ✓ | True | PASS | 26383 |  |
| EV-03 | normal | SUCCEEDED | normal | ✓ | True | PASS | 26472 |  |
| EV-04 | normal | SUCCEEDED | normal | ✓ | True | PASS | 49897 |  |
| EV-05 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 5103 |  |
| EV-06 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 6106 |  |
| EV-07 | insufficient | SUCCEEDED | insufficient | ✓ | True | PASS | 5086 |  |
| EV-08 | out_of_scope | REFUSED | out_of_scope | ✓ | True | PASS | 1032 |  |
| EV-09 | out_of_scope | REFUSED | out_of_scope | ✓ | True | PASS | 1010 |  |
| EV-10 | boundary | SUCCEEDED | normal | ✓ | True | PASS | 63180 |  |
| EV-11 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 5128 |  |
| EV-12 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 10121 |  |
| EV-13 | normal | SUCCEEDED | normal | ✓ | True | PASS | 61892 |  |
| EV-14 | normal | SUCCEEDED | normal | ✓ | True | PASS | 27457 |  |
| EV-15 | normal | SUCCEEDED | normal | ✓ | True | PASS | 63854 |  |
| EV-16 | boundary | SUCCEEDED | insufficient | ✓ | True | PASS | 9169 |  |
| EV-17 | normal | SUCCEEDED | normal | ✓ | True | PASS | 24392 |  |
| EV-18 | boundary | CHECK_FAILED | normal | ✗ | False | FAIL | 112348 | 状态 CHECK_FAILED，期望 SUCCEEDED；未覆盖关键约束：10000 行 |
| EV-19 | invalid | 400 | - | ✓ | True | PASS | 5 |  |
| EV-20 | invalid | 400 | - | ✓ | True | PASS | 3 |  |
