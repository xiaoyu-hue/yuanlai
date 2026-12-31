# 二期实现记录与接口契约

状态：数据层与界面均已实现，待真机与真实账号验证
适用范围：W2-01 至 W2-10 的数据层实现、待配置项与界面接入。
原则：与《06-SECURITY-PRIVACY-COMPLIANCE》一致——凭据不进应用包、权限最小化、状态不撒谎。

---

## 1. 交付范围

| 工作包 | 数据层交付 | 界面交付 |
|---|---|---|
| W2-01 GitHub 登录 | 设备授权全流程、令牌加密存储、续期、失效同步、账号状态流 | 连接页、用户码展示与浏览器跳转 |
| W2-02 权限分级 | 只读与写入 scope 分离申请、写入前数据层拦截 | 首次写入时的说明与升级授权入口 |
| W2-03 Star 同步 | Star 拉取、差异预览、加 Star 与取消 Star | 差异确认页 |
| W2-04 关注动态 | 关注列表、received_events 归一化、缓存回退 | 关注页 |
| W2-05 讨论 | 议题列表、评论列表、回复 | 讨论板块与草稿保留 |
| W2-06 APK 直达 | 资产识别、架构排序、校验值解析、文件指纹校验、版本忽略 | 下载管理、安装引导、校验拦截提示 |
| W2-07 AI 导读 | 可插拔后端客户端、降级信号 | 导读呈现与来源标注 |
| W2-09 通知中心 | 通知列表、标记已读、缓存回退 | 通知页与角标 |
| W2-08 深链 | 仓库链接解析（与搜索直达、剪贴板提示共用） | 清单意图过滤、子路径降级到仓库详情、异常链接安全降级 |
| W2-10 涨星榜 | 快照 growth 字段、流水线差分写入、榜单指标 | 涨星榜页签、积累中说明与口径明示 |

## 2. 待配置项（项目负责人操作）

client_id 已内置官方值开箱可用，设置页可覆盖为自建值、清空恢复内置；AI 导读后端地址未配置时明确报未配置，不发请求、不静默失败。

### 2.1 GitHub OAuth App 的 client_id

1. 官方 OAuth App「源来 Yuanlai」已创建并开启 Device Flow，client_id 内置为应用默认值，开箱可登录。
2. 自建可选：在 GitHub 创建自己的 OAuth App 并开启 Device Flow，将其 client_id 填入应用设置覆盖，清空恢复内置。client_id 不是密钥，设备授权流程不使用 client_secret，应用包内不放任何密钥。
3. 如需令牌自动续期，在 OAuth App 设置中开启令牌过期（expiring tokens）；未开启时令牌长期有效直至撤销，代码两种情况均支持。

### 2.2 AI 导读后端地址

后端就绪后将基地址填入应用设置。未填时导读回退人工导读或原文。模型密钥、生成成本上限与抽检在后端管理，应用内无密钥。

## 3. 登录与权限口径

- 只读连接 scope：`read:user notifications`。通知接口为 GitHub 官方要求 `notifications` scope 才能读取，故只读层级包含该项；它只允许读通知与标记已读，不授予仓库写入。
- 写入 scope：`public_repo`，在首次使用加 Star、回复议题等写入功能时单独申请。申请界面须以大白话写清：该权限的实际范围、源来实际用途、撤销路径。拒绝后只读功能可用。
- 数据层在写入请求发出前校验 scope，未授权直接返回 `WritePermissionRequired` 错误，不发请求。
- 令牌经 Android Keystore 的 AES-256-GCM 密钥加密后存入 DataStore，落盘只有密文；不进日志、导出与备份。
- 令牌过期前 5 分钟视为需续期；有 refresh_token 时静默续期，续期被拒或接口返回 401 时清除令牌并将账号状态同步为失效，全部页面一致。
- 断开连接只清除本机凭据与账号缓存，不清本机收藏与笔记；撤销 GitHub 侧授权的指引由界面提供，指向 GitHub 授权管理页面。
- 认证请求头仅附加到 `api.github.com`，设备授权等 `github.com` 域名请求永不带令牌。

## 4. 数据口径

- 本机收藏与 GitHub Star 分开保存。差异预览给出两边都有、仅本机、仅 Star 三类集合，确认前不改动任何一侧；取消 Star 不删本机记录，导入 Star 不自动覆盖本机分组。
- 关注动态与通知第一页写入账号缓存（数据库版本 3 新增 `account_cache` 表，键含账号登录名）；网络失败时回退缓存。断开连接或账号失效时整表清理，禁止串号。
- 通知默认只拉未读；角标只数未读事项。
- 回复议题失败返回明确错误，草稿由界面层保留。
- APK 只认项目官方发布资产：排除源码包、文档包、调试包与校验文件；排序为 arm64 优先、universal 次之，其余架构随后，未标注架构不冒充通用包。校验值取资产 digest 的 `sha256:` 前缀；未公布时明示未校验，不把无校验说成已校验；不一致时界面拦截安装引导。忽略版本按仓库与标签记录，忽略后不再反复提醒同一版本。
- APK 下载为应用内下载到应用专属目录（流式写入半成品、完成改名、取消清理），校验后经 FileProvider 拉起系统安装器；清单含 REQUEST_INSTALL_PACKAGES 权限，系统仍要求用户单独允许安装，界面明示并引导。共享范围仅应用专属下载目录。
- 深链只接 github.com 与 www.github.com 的 https 仓库链接，子路径降级到仓库详情；保留路径、单段路径与异常链接安全降级。域名非自有、无应用链接验证，系统会让用户选择打开方式。

## 5. AI 导读接口契约

请求：

```
GET {base}/v1/guides/{owner}/{repo}
Accept: application/json
```

成功响应（200）：

```json
{
  "fullName": "owner/repo",
  "title": "中文标题",
  "oneLiner": "一句导读",
  "body": "导读正文（Markdown）",
  "source": "AI 生成",
  "generatedAtEpochMs": 1766880000000
}
```

约定：

1. `source` 与生成日期必填。缺来源标注的响应客户端拒绝呈现，按不可用降级。
2. `fullName` 如返回须与请求一致，不一致拒绝呈现。
3. 无此导读返回 404，客户端降级为人工导读或原文，不重试轰炸。
4. 后端负责生成输入约束（仅项目说明与元数据）、缓存、成本硬上限与上线抽检；超限时后端返回 404 或 503 触发降级，不产生不可控费用。
5. 客户端不携带任何密钥与用户令牌请求导读接口。

## 6. 涨星榜口径

- 快照每项目新增可选 `growth` 字段：`delta1d`、`delta3d`、`delta7d`、`dataInsufficient`。旧快照无此字段时应用正常解析，按数据不足处理。
- 流水线 `generate` 读取 `star-history.jsonl` 计算差分并写入快照；`enrich-growth` 子命令可对已有快照单独写入。当前值以快照内 Star 数为准。
- 窗口内无基准记录时对应增量为 null 且 `dataInsufficient` 为真；异常项目（Star 倒退超过 5% 或单日暴涨超过 50%）增量全部置 null。
- `STAR_GROWTH` 榜按 7 天增量排序，仅含窗口完整且非异常项目；无合格项目时不写该榜，界面不展示空榜。榜单行指标为 7 天增量，口径文案随榜单下发至界面明示。
- 候选池为各频道热门项目并集，非全站排名，界面须明示。

## 7. 界面接入接口清单

入口为 `AppContainer.accountRepository`、`AppContainer.aiGuideClient`、`AppContainer.phase2Preferences`。界面已全部接入以下接口。

| 接口 | 用途 |
|---|---|
| `accountRepository.state` | 账号状态流：未连接、连接中（用户码与验证地址）、已连接（账号与是否已核实）、失效 |
| `accountRepository.restore()` | 启动时恢复连接状态 |
| `accountRepository.beginLogin(writeAccess)` | 申请设备码，界面展示用户码并引导浏览器授权 |
| `accountRepository.awaitLogin(authorization)` | 轮询等待授权完成，可取消 |
| `accountRepository.disconnect()` | 断开连接 |
| `accountRepository.hasWriteAccess()` | 判断是否需要升级授权 |
| `accountRepository.starredRepos()` / `starSyncPreview()` | Star 列表与差异预览 |
| `accountRepository.setStarred(fullName, starred)` | 加 Star 与取消 Star |
| `accountRepository.isStarred(fullName)` | 单个仓库 Star 状态（详情页，204/404 判定） |
| `accountRepository.following()` / `activity(page)` | 关注列表与关注动态 |
| `accountRepository.notifications()` / `markNotificationRead(id)` | 通知列表与标记已读 |
| `accountRepository.issues(fullName)` / `issueComments(...)` / `replyIssue(...)` | 议题、评论、回复 |
| `identifyApks(release.assets)` / `verifyApkFile(file, sha256)` | APK 识别排序与下载后校验 |
| `phase2Preferences.isVersionIgnored(...)` / `setVersionIgnored(...)` | 忽略版本读写 |
| `phase2Preferences.setGithubClientId(...)` / `setAiGuideBaseUrl(...)` | 设置页写入待配置项 |
| `aiGuideClient.guide(fullName)` | AI 导读三态结果：可用、未配置、不可用降级 |

## 8. 未验证项

- 设备授权、令牌续期与 Keystore 加密未经真机与真实 OAuth App 验证，待配置 client_id 后在真机走通登录、写入升级、续期、失效、断开五条路径。
- APK 识别未经 20 个真实项目发布资产实测（P-07）；下载、校验拦截与系统安装器拉起已实现，未经真机安装验证。
- 深链解析有单元测试覆盖，未经真机从浏览器与其它应用跳转验证。
- AI 导读后端未建，客户端按契约实现并以解析测试覆盖，界面降级路径未接真实后端验证。
- 涨星榜依赖连续记录满 7 天后才有完整窗口数据，积累中状态已在界面明示。
