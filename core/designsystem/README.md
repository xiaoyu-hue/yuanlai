# core:designsystem

设计令牌、主题、通用组件与图标的单一数据源。不依赖任何功能模块与数据模块。

## 令牌

- 颜色：`ColorTokens.kt`，浅色宣纸暖白、墨色、朱砂；深色深蓝黑、星光金。
  业务代码只引用语义令牌或 `MaterialTheme.colorScheme`，禁止裸色值。
- 间距、圆角、字阶、动效、图标尺寸：`Tokens.kt`。
  禁止阶梯外数值进入界面代码。
- 主题：`YuanlaiTheme`，外观三档浅色、深色、跟随系统。

## 组件

| 组件 | 文件 | 说明 |
| --- | --- | --- |
| PrimaryButton / SecondaryButton / QuietButton | components/Buttons.kt | 主、次、文字三档，热区不小于 48dp |
| SelectChip / InfoTag | components/Chips.kt | 筛选胶囊与只读标签，选中态双重编码 |
| SearchEntryBar / SearchInputField | components/SearchField.kt | 搜索入口条与输入框 |
| YuanlaiCard / StatBar | components/Cards.kt | 卡片容器与元数据条 |
| YuanlaiBottomSheet / YuanlaiSnackbarHost | components/SheetAndToast.kt | 底部弹层与轻提示，支持撤销动作 |
| SkeletonBlock / CardSkeleton / EmptyState / ErrorState / OfflineBanner | components/StateComponents.kt | 四状态组件 |

每个组件带预览。文案由调用方传入大白话文本，组件不拼装业务提示。
