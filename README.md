# 源来 Yuanlai

**源来，开源可以这样逛。**

源来是一款面向中文用户的开源项目浏览应用，运行于 Android。它把 GitHub 上的开源项目做成双列图文卡片信息流，配人工中文导读、热榜、搜索、项目详情、README 与源码阅读，以及本机收藏与笔记。用户先看懂一个项目能解决什么问题，再决定是否深入阅读代码或安装使用。

[![CI](https://github.com/xiaoyu-hue/yuanlai/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaoyu-hue/yuanlai/actions/workflows/ci.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
[![Docs: CC BY 4.0](https://img.shields.io/badge/Docs-CC%20BY%204.0-lightgrey.svg)](docs/LICENSE)
![Android](https://img.shields.io/badge/Android-9.0%2B-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-purple.svg)

> 状态：正式发布 1.0.0（versionCode 2），2026-12-31。一期（访客模式完整闭环）与二期（GitHub 登录与互动）已完成并通过 CI；三期（作品流与投稿）未开始。功能边界以本文「特性」与「已知限制」为准，不夸大未完成项。

## 目录

- [为什么做源来](#为什么做源来)
- [特性](#特性)
- [界面](#界面)
- [下载与安装](#下载与安装)
- [快速开始](#快速开始)
- [从源码构建](#从源码构建)
- [架构](#架构)
- [数据与快照流水线](#数据与快照流水线)
- [隐私与权限](#隐私与权限)
- [路线图](#路线图)
- [贡献](#贡献)
- [文档索引](#文档索引)
- [许可证](#许可证)
- [致谢](#致谢)

## 为什么做源来

GitHub 是开源项目的主要集散地，但对中文用户并不友好：

- 项目简介与 README 以英文为主，判断一个项目值不值得看，成本很高。
- 发现机制面向开发者：搜索、趋势页与社交关系，而不是「逛」。
- 移动端阅读体验有限：README、源码、发布版本分散在多个页面。

源来的做法：

- **中文导读先行**：精选项目配人工撰写的中文导读（是什么、解决什么、适合谁、怎么上手），标注来源，不冒充官方说明。
- **信息流式发现**：双列瀑布流、频道、热榜，像刷图文应用一样逛开源项目。
- **访客模式完整可用**：不登录、不联网也能逛随包快照；登录只用于 Star 同步、关注、通知与讨论等互动。
- **克制与透明**：零遥测、最小权限、数据口径明示，榜单不凑数。

## 特性

### 发现与阅读（一期）

- **随包快照**：安装包内置精选项目快照（六频道：安卓应用、效率工具、开发工具、自托管、人工智能、生活娱乐），冷启动零网络请求，断网可逛。
- **人工中文导读**：每篇四段结构并标注来源；详情页可切换导读与原文简介。
- **发现流**：双列瀑布流、频道筛选、首次启动频道选择、下拉刷新在线补充、长按快捷菜单。
- **热榜**：总榜、新锐榜、活跃榜、涨星榜四个页签，口径与数据时间在页内明示，数据过期有提示；样本不足时显示说明，不凑数。
- **搜索**：输入防抖、筛选胶囊、搜索历史、热门词、零结果救援建议；粘贴 GitHub 仓库链接可直达详情；本地快照结果优先，在线结果合并，接口限额时自动降级并说明。
- **项目详情**：封面、中文导读、数据条（Star、Fork、议题、许可证、归档状态）、发布版本列表、相关推荐、作者主页。
- **README 原生渲染**：不用网页视图，应用内解析渲染 Markdown 子集。
- **源码浏览器**：目录筛选、面包屑导航、语法高亮、行号、字号调节；二进制与大文件自动降级说明。
- **个人资产**：收藏、喜欢、笔记、浏览历史四个页签，取消操作可撤销，页内搜索，空状态引导。
- **设置**：外观浅色/深色/跟随系统、字号、图片质量与省流量、缓存清理（不删个人资产）、历史与剪贴板开关、数据导出导入（含导入预览与损坏文件拒绝）、检查更新、意见反馈、开源许可。
- **分享与剪贴板**：系统文本分享；复制 GitHub 链接后打开应用有轻提示直达。

### 登录与互动（二期）

- **GitHub 设备授权登录**：内置官方 OAuth App 的 Client ID（公开标识符，非密钥），开箱可登录，也可在设置中覆盖为自建值；应用内不保存任何密钥；只读权限先行（读资料与通知），写入权限（加 Star、回复议题）首次使用时单独说明再申请。令牌用 Android Keystore 加密存储，支持续期，失效时各页同步显示未连接。
- **Star 同步**：差异预览分三类（仅 GitHub、仅本机、都有），可逐项或批量加 Star、导入本机收藏；取消 Star 不删除本机收藏。详情页有 Star 按钮。
- **关注动态与通知中心**：动态流分页加离线缓存；通知未读角标，点击标记已读并跳详情。
- **议题讨论**：议题列表与筛选、评论分页、回复；提交前确认身份与目标，失败保留草稿。
- **APK 直达**：详情页安装包板块识别官方发布资产（版本、大小、架构、校验值），应用内下载并做 SHA-256 校验，不一致拦截不给安装，未公布校验值时明示并二次确认；一致后拉起系统安装器；可忽略某个版本。
- **深链**：github.com 仓库链接可用源来打开直达详情，子路径降级到仓库详情，异常链接安全降级。
- **涨星榜数据**：流水线每日记录 Star 历史并计算 1/3/7 天增量写入快照；数据积累满窗口前榜单显示「积累中」。
- **AI 导读（可选）**：客户端与接口契约已完成，后端地址可插拔配置；未配置时静默降级为人工导读，不影响其他功能。

### 已知限制

- 机器翻译未接入，长尾项目显示原文简介；AI 导读后端未部署。
- 分享为系统文本分享，无分享图生成。
- 检查更新查 GitHub 发布页，正式版本为 1.0.0。
- 真机手感、滚动性能、读屏走查持续验证中；截图回归尚未建立。
- 涨星榜依赖每日数据积累，窗口未满前数据不完整。

## 界面

真实截图待发布候选阶段补齐，本文不放示意图冒充。各页功能对应关系：

| 页面 | 入口 | 主要功能 |
| --- | --- | --- |
| 发现 | 底部导航「发现」 | 双列瀑布流、频道筛选、下拉刷新、长按菜单 |
| 热榜 | 底部导航「热榜」 | 总榜/新锐榜/活跃榜/涨星榜、口径与数据时间 |
| 搜索 | 发现页搜索框 | 防抖搜索、筛选、历史、链接直达 |
| 详情 | 点击任意项目卡片 | 导读、数据条、Star、APK 直达、README、议题入口 |
| 源码 | 详情页源码入口 | 目录、面包屑、高亮、行号、字号 |
| 收藏 | 底部导航「收藏」 | 收藏/喜欢/笔记/历史四页签 |
| 我的 | 底部导航「我的」 | 账号区、Star 同步、关注动态、通知、设置 |

设计语言：浅色宣纸暖白、墨色、朱砂点缀；深色深蓝黑、星光金。全部颜色、间距、圆角、字阶与动效由设计令牌单一来源管理，见 `core/designsystem`。

## 下载与安装

- 系统要求：Android 9.0（API 28）及以上。
- 包名：`yuanlai.app`。
- 正式发布渠道为本仓库 GitHub Releases，1.0.0 正式签名 APK 见 Release 资产；也可按「从源码构建」自行构建安装。
- 正式签名证书 SHA-256 指纹（核对安装包来源用）：

```text
09:D2:BD:EA:0B:86:2A:63:8C:09:82:E7:FA:62:95:A7:E6:2F:83:85:08:B9:D3:C2:A7:31:DB:93:59:B2:56:D1
```

安装未知来源应用时系统会弹出提示，确认来源为本仓库发布页或自行构建后再允许。

## 快速开始

1. 安装后首次打开选择感兴趣的频道，进入发现流；不登录即可使用全部一期功能。
2. 点卡片看中文导读与详情；收藏、记笔记都在本机，不上传。
3. 想同步 Star、看关注动态与通知时，到「我的」连接 GitHub，按页面验证码在浏览器授权。
4. 复制任意 GitHub 仓库链接后打开源来，可直达该项目详情。

## 从源码构建

### 环境

| 工具 | 版本（仓库锁定） |
| --- | --- |
| JDK | 21（CI 使用 Temurin 21） |
| Gradle | 9.9.4（Wrapper，`gradle/wrapper/gradle-wrapper.properties`） |
| Android Gradle Plugin | 9.5.3 |
| Kotlin | 2.5.0 |
| Compose BOM | 2026.12.00 |
| compileSdk / targetSdk / minSdk | 37.1 / 36 / 28 |

依赖版本统一在 `gradle/libs.versions.toml`，登记与许可证见 [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)。

### 构建与测试

```bash
git clone https://github.com/xiaoyu-hue/yuanlai.git
cd yuanlai

# 构建调试包
./gradlew :app:assembleDebug

# 单元测试（全部模块）
./gradlew :app:testDebugUnitTest :core:designsystem:testDebugUnitTest \
  :core:model:testDebugUnitTest :core:common:testDebugUnitTest \
  :core:database:testDebugUnitTest :core:network:testDebugUnitTest \
  :data:repository:testDebugUnitTest

# 格式与静态检查
./gradlew ktlintCheck
./gradlew :app:lintDebug

# 快照流水线测试（Python 标准库，无第三方依赖）
python3 -m unittest discover -s tools/snapshot-pipeline -p 'test_*.py'
```

调试包输出在 `app/build/outputs/apk/debug/`。

### 正式签名构建

正式签名读取仓库根目录本地文件 `keystore.properties`（已被 `.gitignore` 排除，禁止提交）：

```properties
storeFile=/absolute/path/to/yuanlai-release.jks
storePassword=******
keyAlias=yuanlai
keyPassword=******
```

```bash
./gradlew :app:assembleRelease   # APK，输出 app/build/outputs/apk/release/
./gradlew :app:bundleRelease     # AAB，输出 app/build/outputs/bundle/release/
```

无签名配置时 release 构建明确报错，不会静默使用 debug 签名。签名密钥与密码不入仓、不进聊天；丢失后已安装用户无法覆盖升级，请离线备份。

### CI

`.github/workflows/ci.yml` 在 push 与 pull request 时运行：ktlint 格式检查、Android lint、七模块单元测试、干净构建并上传 debug APK 产物。截图回归后置，原因见 [docs/07-TESTING-RELEASE-OPEN-SOURCE.md](docs/07-TESTING-RELEASE-OPEN-SOURCE.md)。

## 架构

单 Activity、Jetpack Compose、Material 3 加自有设计令牌；ViewModel 加 StateFlow 管理状态；Room 本地数据库；OkHttp 加 Retrofit 网络层；手动依赖组装，不引入 DI 框架。模块按职责拆分，避免超级单文件与过度抽象：

```text
┌─────────────────────────────────────────────────────┐
│ app                                                 │
│ 单 Activity、导航、发现/热榜/搜索/详情/源码/收藏/我的 │
├──────────────┬──────────────┬───────────────────────┤
│ core:        │ data:        │ core:network          │
│ designsystem │ repository   │ OkHttp+Retrofit       │
│ 令牌与组件库  │ 缓存优先仓库层 │ 限额感知、条件请求      │
├──────────────┴──────────────┴───────────────────────┤
│ core:database（Room）  core:model  core:common       │
│ 收藏/笔记/历史/缓存表   领域模型     通用工具与错误分级  │
└─────────────────────────────────────────────────────┘
        │                              │
        ▼                              ▼
  随包快照 snapshot.json        GitHub API（访客限额内）
  content/ 每日流水线更新        登录后走用户令牌
```

| 模块 | 职责 |
| --- | --- |
| `app` | 界面与导航：发现、热榜、搜索、详情、源码、收藏、我的、设置 |
| `core:designsystem` | 设计令牌（颜色/间距/圆角/字阶/动效）与基础组件库 |
| `core:model` | 领域模型 |
| `core:common` | 通用工具、错误分级与大白话文案 |
| `core:database` | Room 数据库：个人资产、接口缓存、导读、榜单、账号缓存 |
| `core:network` | GitHub API 客户端、限额感知、条件请求、请求预算 |
| `data:repository` | 缓存优先的仓库层：快照装载、搜索合并、同步逻辑 |

关键约束：

- 访客模式冷启动零请求；缓存新鲜时不发请求，过期且限额充足才条件重验证，限额不足用旧缓存并说明。
- 数据库显式迁移，不丢用户数据；清理缓存只动缓存表，不触碰收藏与笔记。
- 全部源码按 ktlint 官方代码风格格式化，`.editorconfig` 固定风格。

## 数据与快照流水线

- 随包快照：`app/src/main/assets/snapshot.json`，精选项目与人工中文导读，安装即可用。
- 每日流水线：`.github/workflows/snapshot.yml` 定时运行 `tools/snapshot-pipeline/snapshot.py`，按频道抓取生成 `content/snapshot.json`，合并时保留人工导读，失败保留上一版；同时把 Star 历史追加到 `content/star-history.jsonl` 并计算 1/3/7 天涨星增量（含缺口标注与异常拦截）。
- 导读来源分级：人工导读优先，AI 导读（可选后端）其次并标注来源与生成日期，未覆盖项目显示原文简介。任何非人工内容都明确标注，不冒充人工或官方。
- 榜单口径在应用内明示，数据时间随快照展示；样本不足不凑数。

流水线说明见 [tools/snapshot-pipeline/README.md](tools/snapshot-pipeline/README.md) 与 [docs/content-snapshot.md](docs/content-snapshot.md)。

## 隐私与权限

- **零遥测**：不收集使用数据，不含广告与第三方统计 SDK。
- **本机优先**：收藏、喜欢、笔记、历史只存本机；导出导入由用户主动触发。
- **令牌安全**：GitHub 令牌用 Android Keystore 加密存储；应用内无任何内置密钥；设备授权流程不经过自有服务器。
- **最小权限**：清单仅声明两项权限：
  - `INTERNET`：访问 GitHub API 与图片。
  - `REQUEST_INSTALL_PACKAGES`：APK 直达时拉起系统安装器，安装与否由系统弹窗与用户决定。
- **剪贴板**：仅在应用打开时检测 GitHub 链接并轻提示，可在设置关闭。
- 所展示第三方项目的名称、截图与内容归各自权利人所有；源来与 GitHub 及所展示项目无隶属关系。

安全与隐私设计细节见 [docs/06-SECURITY-PRIVACY-COMPLIANCE.md](docs/06-SECURITY-PRIVACY-COMPLIANCE.md)。

## 路线图

| 阶段 | 内容 | 状态 |
| --- | --- | --- |
| 一期 | 访客模式：发现、热榜、搜索、详情、导读、源码、本地资产 | 已完成 |
| 二期 | GitHub 登录、Star 同步、关注、通知、讨论、APK 直达、深链、涨星榜 | 已完成（AI 导读后端待部署） |
| 发布 | 正式签名、开源许可、公开仓库、首个正式版本 1.0.0 | 已完成 |
| 三期 | 作品流（玩一玩）、投稿与审核、后端服务 | 未开始，先出规格再实施 |

## 贡献

欢迎 issue 与 pull request。提交前请注意：

1. 大改动先开 issue 讨论，避免与既定规格冲突；规格见 `docs/` 文档组。
2. 代码按 ktlint 官方风格，提交前跑 `./gradlew ktlintCheck` 与相关模块单元测试。
3. 新行为补单元测试；数据库变更必须写显式迁移。
4. 新增第三方依赖须登记 [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md) 并核对许可证；GPL/AGPL 代码不并入。
5. 不提交密钥、令牌、`keystore.properties` 与 `local.properties`。
6. 文档与代码同步更新，变更记入 [CHANGELOG.md](CHANGELOG.md)（Keep a Changelog 格式）。

中文导读贡献同样欢迎：按四段结构（是什么、解决什么、适合谁、怎么上手）撰写并注明来源。

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [01 产品需求](docs/01-PRD.md) | 定位、用户、功能范围与验收 |
| [02 架构设计](docs/02-ARCHITECTURE.md) | 模块划分、数据流、关键约束 |
| [03 实施计划](docs/03-IMPLEMENTATION-PLAN.md) | 里程碑与任务拆分 |
| [04 UI/UX 设计系统](docs/04-UI-UX-DESIGN-SYSTEM.md) | 设计令牌、组件、状态规范 |
| [05 数据与内容](docs/05-DATA-AND-CONTENT.md) | 快照、导读、榜单口径 |
| [06 安全隐私合规](docs/06-SECURITY-PRIVACY-COMPLIANCE.md) | 权限、令牌、隐私边界 |
| [07 测试发布与开源](docs/07-TESTING-RELEASE-OPEN-SOURCE.md) | 门禁、签名、发布流程 |
| [08 决策与开放问题](docs/08-DECISIONS-AND-OPEN-QUESTIONS.md) | 已定决策与待定事项 |
| [09 二期实现记录](docs/09-PHASE2.md) | 二期接口契约与未验证项 |
| [依赖登记](docs/DEPENDENCIES.md) | 全部依赖版本与许可证 |
| [快照说明](docs/content-snapshot.md) | 快照格式与流水线 |
| [变更记录](CHANGELOG.md) | 版本变更 |

## 许可证

源来采用分层许可：

- **代码**（源代码与构建脚本）：[Apache License 2.0](LICENSE)，官方全文。
- **文档**（`docs/` 及 README、CHANGELOG 等项目文档）：[Creative Commons Attribution 4.0 International（CC BY 4.0）](docs/LICENSE)，官方全文；使用时请注明「源来 Yuanlai」及来源链接，并标明是否作过修改。
- **第三方组件与依赖**：保留其原有许可证与版权声明，清单见 [NOTICE](NOTICE) 与 [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)。
- 所展示第三方项目的名称、截图与内容归各自权利人所有，不在本项目许可范围内。


## 致谢

源来站在开源社区的肩膀上。以下逐项列出本项目真实使用的开源项目与依赖：名称与锁定版本、在本项目中的用途与所在模块、许可证与官方链接。版本集中锁定于 `gradle/libs.versions.toml`，完整登记与选型理由见 [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)，版权清单见 [NOTICE](NOTICE)。全部第三方组件与依赖保留其原有许可证与版权声明，本项目的 Apache-2.0 / CC BY 4.0 不替代、不覆盖其条款。

### 界面与架构（AndroidX 官方库）

| 项目 | 版本 | 用途（所在模块） | 许可证 |
| --- | --- | --- | --- |
| [Jetpack Compose](https://developer.android.com/jetpack/compose)（含 Compose BOM、UI、UI Graphics、Tooling Preview） | BOM 2026.12.00 | 声明式界面框架，全部页面与组件（`app`、`core:designsystem`） | Apache-2.0 |
| [Material 3 for Compose](https://m3.material.io/) | 随 Compose BOM | 设计系统基线，自有设计令牌在其上定制（`core:designsystem`） | Apache-2.0 |
| [AndroidX Activity Compose](https://developer.android.com/jetpack/androidx/releases/activity) | 1.13.1 | 单 Activity 入口（`app`） | Apache-2.0 |
| [AndroidX Navigation Compose](https://developer.android.com/jetpack/androidx/releases/navigation) | 2.10.2 | 页面导航与深链路由（`app`） | Apache-2.0 |
| [AndroidX Lifecycle ViewModel Compose](https://developer.android.com/jetpack/androidx/releases/lifecycle) | 2.11.0 | 界面状态持有，官方 MVVM（`app`） | Apache-2.0 |
| [AndroidX Lifecycle Runtime Compose](https://developer.android.com/jetpack/androidx/releases/lifecycle) | 2.11.0 | 生命周期感知状态收集（`app`） | Apache-2.0 |
| [AndroidX Core KTX](https://developer.android.com/jetpack/androidx/releases/core) | 1.20.0 | Android 核心 API 的 Kotlin 扩展（`app`） | Apache-2.0 |

### 数据与存储

| 项目 | 版本 | 用途（所在模块） | 许可证 |
| --- | --- | --- | --- |
| [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room)（Runtime、KTX、Compiler、Testing） | 2.8.5 | 本地数据库：收藏、笔记、历史、缓存、账号缓存（`core:database`） | Apache-2.0 |
| [AndroidX DataStore Preferences](https://developer.android.com/jetpack/androidx/releases/datastore) | 1.3.0 | 偏好持久化：外观、字号、频道选择等（`app`、`data:repository`） | Apache-2.0 |

### 网络与图片

| 项目 | 版本 | 用途（所在模块） | 许可证 |
| --- | --- | --- | --- |
| [OkHttp](https://square.github.io/okhttp/) | 5.5.1 | HTTP 客户端与拦截器链：限额感知、条件请求、令牌注入（`core:network`） | Apache-2.0 |
| [Retrofit](https://square.github.io/retrofit/)（含 kotlinx.serialization 转换器） | 3.0.0 | GitHub API 接口声明与响应转换（`core:network`） | Apache-2.0 |
| [Coil](https://coil-kt.github.io/coil/)（Coil Compose、Coil Network OkHttp） | 3.7.0 | 图片加载与缓存：封面、头像、README 图片，与 OkHttp 共用连接池（`app`） | Apache-2.0 |

### 语言、异步与序列化（JetBrains）

| 项目 | 版本 | 用途（所在模块） | 许可证 |
| --- | --- | --- | --- |
| [Kotlin](https://kotlinlang.org/)（含 Compose 与序列化编译插件） | 2.5.0 | 开发语言与编译插件（全模块） | Apache-2.0 |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines)（Android、Test） | 1.11.0 | 异步任务与状态流（全模块） | Apache-2.0 |
| [kotlinx.serialization JSON](https://github.com/Kotlin/kotlinx.serialization) | 1.13.0 | JSON 序列化：快照、API 响应、导出导入（`app`、`core:network`、`data:repository`） | Apache-2.0 |

### 构建、测试与持续集成

| 项目 | 版本 | 用途 | 许可证 |
| --- | --- | --- | --- |
| [Android Gradle Plugin](https://developer.android.com/build) | 9.5.3 | Android 构建 | Apache-2.0 |
| [Gradle](https://gradle.org/)（Wrapper 锁定） | 9.9.4（Wrapper 锁定） | 构建系统 | Apache-2.0 |
| [KSP](https://github.com/google/ksp) | 2.3.16 | Room 编译期代码生成 | Apache-2.0 |
| [ktlint](https://github.com/pinterest/ktlint)（Gradle 插件） | 15.0.1 | Kotlin 格式门禁 | MIT |
| [JUnit](https://junit.org/junit4/) | 4.13.2 | 单元测试 | EPL-1.0 |
| [Robolectric](https://robolectric.org/) | 4.18.1 | 宿主机数据库测试（`core:database`） | MIT |
| [AndroidX Test Core](https://developer.android.com/jetpack/androidx/releases/test) | 1.7.0 | 测试上下文 | Apache-2.0 |
| [GitHub Actions](https://github.com/features/actions)（actions/checkout、actions/setup-java、actions/upload-artifact、actions/setup-python） | 见 `.github/workflows/` | CI 门禁与每日快照流水线 | MIT |

### 内容、数据与基础设施

- [GitHub REST API](https://docs.github.com/en/rest)：项目数据、搜索、Star、关注动态、通知、议题讨论与发布资产的来源；访客模式以随包快照与强缓存控制请求量，登录采用设备授权流程，内置公开 Client ID 且不内置任何密钥。
- 快照中收录的每一个开源项目及其作者：中文导读为本项目撰写并标注来源，所展示项目的名称、截图与内容归各自权利人所有。
- [Keep a Changelog](https://keepachangelog.com/) 与[语义化版本](https://semver.org/)：变更记录与版本号规范。

依赖纪律：官方库优先，第三方每类只引入一个；禁止并入 GPL 代码；新增依赖须登记许可证、体积影响与移除方案（见 [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)）。
