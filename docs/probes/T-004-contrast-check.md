# T-004 设计令牌对比度核查记录

日期：2026-12-26
方法：按 WCAG 相对亮度公式脚本实测令牌色值对；同一组断言写入
`core/designsystem` 单元测试 `ContrastTest`，后续改色自动回归。
标准：正文不低于 4.5:1，大字与图标不低于 3:1（设计系统文档 2.4）。

## 浅色主题

| 令牌对 | 色值 | 对比度 |
|---|---|---|
| onBackground/background | #1E1B16 / #FAF7F0 | 16.04:1 |
| onSurface/surface | #1E1B16 / #FFFDF8 | 16.88:1 |
| onSurfaceVariant/surface | #5C554A / #FFFDF8 | 7.24:1 |
| onSurfaceVariant/background | #5C554A / #FAF7F0 | 6.88:1 |
| onPrimary/primary | #FFFFFF / #B73724 | 5.86:1 |
| onPrimaryContainer/primaryContainer | #6E1D10 / #F9E2DC | 9.18:1 |
| onSecondary/secondary | #FFFFFF / #315C5B | 7.47:1 |
| primary/background | #B73724 / #FAF7F0 | 5.47:1 |
| error/background | #B3261E / #FAF7F0 | 6.11:1 |
| success/background | #2E6B34 / #FAF7F0 | 6.00:1 |
| warning/background | #8A5A00 / #FAF7F0 | 5.54:1 |
| tertiary/background | #8A6414 / #FAF7F0 | 5.02:1 |

## 深色主题

| 令牌对 | 色值 | 对比度 |
|---|---|---|
| onBackground/background | #E9E4D8 / #0D1420 | 14.55:1 |
| onSurface/surface | #E9E4D8 / #141D2C | 13.33:1 |
| onSurfaceVariant/surface | #A9B0BC / #141D2C | 7.75:1 |
| onSurfaceVariant/background | #A9B0BC / #0D1420 | 8.46:1 |
| onPrimary/primary | #241A02 / #E3B341 | 8.82:1 |
| onPrimaryContainer/primaryContainer | #F6E8C3 / #4A3A10 | 9.06:1 |
| onSecondary/secondary | #0B2422 / #8FC1BC | 8.16:1 |
| primary/background | #E3B341 / #0D1420 | 9.48:1 |
| error/background | #F2B8B5 / #0D1420 | 10.81:1 |
| success/background | #9BD3A4 / #0D1420 | 10.76:1 |
| warning/background | #E8C47A / #0D1420 | 11.08:1 |
| tertiary/background | #E07A63 / #0D1420 | 6.27:1 |

## 结论

24 组正文级令牌对全部不低于 4.5:1，最低为浅色 tertiary/background
5.02:1。令牌数值与设计系统文档 2.1-2.3 一致，本轮未调整色值。
