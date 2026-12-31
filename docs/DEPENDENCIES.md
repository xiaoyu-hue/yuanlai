# 依赖登记表

依赖纪律：官方库优先，第三方每类只引入一个；新增依赖说明官方替代为何不足，
登记许可证、体积影响与移除方案。版本集中锁定于 `gradle/libs.versions.toml`，
升级为独立任务。全部版本于引入时经 Google Maven / Maven Central 元数据
核查为最新稳定版，无预发布版。

## 运行时依赖

| 依赖 | 版本 | 许可证 | 用途 | 官方替代评估 |
| --- | --- | --- | --- | --- |
| AndroidX Compose BOM | 2026.12.00 | Apache-2.0 | 界面框架与 Material 3 | 官方方案 |
| AndroidX Activity Compose | 1.13.1 | Apache-2.0 | 单 Activity 入口 | 官方方案 |
| AndroidX Navigation Compose | 2.10.2 | Apache-2.0 | 页面导航 | 官方方案 |
| AndroidX DataStore Preferences | 1.3.0 | Apache-2.0 | 偏好持久化 | 官方方案 |
| AndroidX Core KTX | 1.20.0 | Apache-2.0 | 核心扩展 | 官方方案 |
| AndroidX Room | 2.8.5 | Apache-2.0 | 本地数据库 | 官方方案 |
| OkHttp | 5.5.1 | Apache-2.0 | HTTP 客户端与拦截器链 | 官方无 HTTP 客户端 |
| Retrofit | 3.0.0 | Apache-2.0 | 接口声明与响应转换 | 官方无接口声明层 |
| kotlinx.serialization JSON | 1.13.0 | Apache-2.0 | JSON 序列化 | 与 Kotlin 配套 |
| kotlinx.coroutines Android | 1.11.0 | Apache-2.0 | 异步与状态流 | 与 Kotlin 配套 |
| AndroidX Lifecycle ViewModel Compose | 2.11.0 | Apache-2.0 | 界面状态持有（官方 MVVM） | 官方方案 |
| AndroidX Lifecycle Runtime Compose | 2.11.0 | Apache-2.0 | 生命周期感知状态收集 | 官方方案 |
| Coil Compose | 3.7.0 | Apache-2.0 | 图片加载与缓存 | 官方无图片加载库，第三方必需项 |
| Coil Network OkHttp | 3.7.0 | Apache-2.0 | Coil 的 OkHttp 网络层 | 与既有 OkHttp 共用连接池 |

网络选型说明：OkHttp + Retrofit 与 Ktor Client 二选一，选前者。
架构文档 11.1 已定 Retrofit 声明接口；OkHttp 拦截器链统一处理
限额响应头与条件请求。Ktor 不引入，避免两套网络栈并存。
移除方案：网络能力集中于 `core:network`，替换不扩散到功能模块。

## 构建与测试依赖

| 依赖 | 版本 | 许可证 | 用途 |
| --- | --- | --- | --- |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 | 构建 |
| Kotlin（含 Compose 与序列化插件） | 2.5.0 | Apache-2.0 | 语言与编译插件 |
| KSP | 2.3.16 | Apache-2.0 | Room 编译期代码生成 |
| ktlint Gradle 插件 | 15.0.1 | MIT | 格式门禁 |
| JUnit | 4.13.2 | EPL-1.0 | 单元测试 |
| Robolectric | 4.18.1 | MIT | 宿主机数据库测试 |
| AndroidX Test Core | 1.7.0 | Apache-2.0 | 测试上下文 |
| kotlinx.coroutines Test | 1.11.0 | Apache-2.0 | 协程测试 |

禁止并入 GPL 代码。第三方库引入前逐项核对许可证原文并登记于本表。

图片加载说明：Coil 为一期唯一图片库，内存缓存上限为可用内存 20%，
磁盘缓存上限 64 MiB；省流量模式由界面层不发起封面与 README 图片请求。
移除方案：图片调用集中于界面组件层，替换不扩散到数据层。
