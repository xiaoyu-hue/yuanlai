# 快照生成流水线（T-015 / T-021 / W2-10）

`snapshot.py` 为源来快照流水线：Python 标准库实现，无第三方依赖。按频道抓取 GitHub 候选项目元数据，生成发现流与榜单快照；同时记录候选池 Star 数，为涨星差分积累数据。探针期结论见 `docs/probes/P-02-rate-limit.md` 与 `docs/probes/P-03-snapshot-pipeline.md`，探针模式已由本版子命令取代。

## 用法

在仓库根目录执行：

```bash
# 生成快照（默认写 content/snapshot.json）
python3 tools/snapshot-pipeline/snapshot.py generate
python3 tools/snapshot-pipeline/snapshot.py generate --out content/snapshot.json

# 把快照候选池 Star 数追加记录到历史文件（每日一次）
python3 tools/snapshot-pipeline/snapshot.py record-stars \
  --snapshot content/snapshot.json --out content/star-history.jsonl

# 按 1 / 3 / 7 天窗口计算涨星差分（默认打印 JSON，可用 --out 写文件）
python3 tools/snapshot-pipeline/snapshot.py diff \
  --history content/star-history.jsonl

# 把涨星差分写入已有快照（generate 已自动执行，本命令供单独补写）
python3 tools/snapshot-pipeline/snapshot.py enrich-growth \
  --snapshot content/snapshot.json --history content/star-history.jsonl

python3 tools/snapshot-pipeline/snapshot.py --help
```

定时运行由 `.github/workflows/snapshot.yml` 承担：每日 UTC 02:17（北京时间 10:17）自动生成快照并记录 Star 历史，有变化才提交推送；也可在 Actions 页面手动触发。

## 快照格式

`snapshot.json` 顶层字段：`version`（格式版本，现为 1）、`batch`（批次标识，如 `snapshot-20261227T021700Z`）、`generatedAtEpochMs`（生成时刻）、`channels`（频道清单：`id` / `name` / `sortOrder`）、`repos`（项目条目）、`ranks`（榜单条目）。

`repos` 每条含仓库元数据（`fullName`、`name`、`ownerLogin`、`ownerAvatarUrl`、`htmlUrl`、`description`、`language`、`topics`、`starCount`、`forkCount`、`openIssueCount`、`licenseName`、`homepageUrl`、`defaultBranch`、`isArchived`、`isFork`、`createdAtEpochMs`、`pushedAtEpochMs`、`updatedAtEpochMs`）与编辑字段（`channelId`、`isFeatured`、`sortWeight`、`coverUrl`、`guide`）。`guide` 为中文导读对象或 `null`，结构与应用导读模型对齐（`source` / `title` / `oneLiner` / `body` / `writtenAtEpochMs`）。

`ranks` 每条含 `kind`（`TOTAL` / `RISING` / `ACTIVE`）、`position`、`fullName`、`metricValue`、`methodology`（统计口径，界面须明示）、`computedAtEpochMs`。

## 候选池与榜单口径

候选池为六个频道（安卓应用、效率工具、开发工具、自托管、人工智能、生活娱乐）各按主题搜索取 Star 最高 30 条的并集，去重后约百余条。候选池不是全站排名，榜单口径必须如实标注：

| 榜单 | 口径 |
|---|---|
| 总榜 TOTAL | 候选池内按 Star 数降序，取前 50 |
| 新锐榜 RISING | 近 2 年（730 天）创建且 Star 不少于 1000，按 Star 数降序，取前 50 |
| 活跃榜 ACTIVE | 近 90 天有推送且 Star 不少于 5000，按 Star 数降序，取前 50 |

跨频道重复项目只保留一条，频道归属取先抓到的频道；旧快照已有人工归属时以旧版为准（见下）。

## 编辑字段合并（人工导读保留）

生成时若输出路径已有旧 `snapshot.json`，按 `fullName` 合并：`guide`、`channelId`、`isFeatured`、`sortWeight`、`coverUrl` 以旧版为准（人工导读与精选编排不被抓取覆盖），其余元数据用新抓取的值。旧版中带导读或标记精选、但本轮未抓到的项目予以保留（元数据为上一版），避免人工精选内容因候选池波动消失；无导读且非精选的旧条目不保留。旧快照损坏（无法解析）时生成失败并保留旧文件，不静默丢弃导读。

## 字段校验与失败保留上一版

每条抓取结果做关键字段完整性校验：`fullName` 格式、`starCount` 为非负整数、`name` / `ownerLogin` / `htmlUrl` 非空、`channelId` 在频道清单内。不合格条目丢弃并在标准错误输出记录原因，不进入快照。

生成全程先抓取、校验、合并，最后原子写（临时文件加 `os.replace`）。网络错误、接口限额（403 / 429 立即停止不重试）、候选池为空或旧快照损坏时，退出码非零并打印原因，上一版文件不被触碰。定时任务据此以失败状态告警，仓库内始终保留上一版可用快照。

## 接口限额与令牌

默认未登录请求 GitHub 搜索接口：未登录搜索限额每分钟 10 次，本工具相邻请求间隔 6.5 秒，一轮 6 次频道搜索约 40 秒。环境变量 `GITHUB_TOKEN` 存在时带令牌请求（搜索限额每分钟 30 次，间隔 2.1 秒）；令牌只从环境读取，不硬编码、不写入产物或日志。定时任务中由 GitHub Actions 注入内置 `GITHUB_TOKEN`，无需另行配置密钥。

## 涨星差分（T-021）

`record-stars` 把快照候选池每个项目的 Star 数追加一行到 `star-history.jsonl`，每行 `{"fullName", "starCount", "recordedAtEpochMs"}`。每日记录一次，连续积累后即可计算涨星榜；涨星榜界面上线不早于连续记录满最长窗口（7 天）。

`diff` 按 1 / 3 / 7 天窗口计算差分，输出 JSON：每项目含当前 Star 数、各窗口差值（`diffs`，含基准值与基准时刻）、缺口标注（`gaps`）、异常标记（`suspicious` 与原因），并给出各窗口排名（`rankings`）。规则：

- 基准记录取目标时刻（当前时刻减窗口天数）容差内最接近的一条：允许早至目标前 1 天、晚至目标后 12 小时，容忍定时任务时刻漂移；
- 窗口内无记录时该窗口差值为 `null` 并在 `gaps` 标注，该项目不进入该窗口排名，不用插值冒充；
- 异常值拦截：相邻记录 Star 倒退超过 5%，或约一日内暴涨超过 50%，标记 `suspicious` 并排除出全部窗口排名，差分明细仍保留供人工复核；
- 取消 Star 造成的正常小幅负增长如实呈现，不做平滑修饰。

二期起 `generate` 读取历史文件把差分写入快照：每项目 `growth` 字段含 `delta1d` / `delta3d` / `delta7d` / `dataInsufficient`，窗口不完整或异常时增量为 `null` 并标记数据不足；`ranks` 增加 `STAR_GROWTH` 榜（按 7 天增量，仅窗口完整且非异常项目，无合格项目时不写该榜）。`growth` 为可选字段，旧快照无此字段时应用正常解析。口径详见 `docs/09-PHASE2.md` 第 6 节。

## 测试

离线单元测试覆盖榜单口径、字段校验丢弃、失败保留旧版、导读合并保留、差分窗口与缺口与异常拦截，全部不联网：

```bash
python3 -m unittest discover -s tools/snapshot-pipeline -v
```

## 边界

本流水线只生成候选池快照与差分数据：中文导读、精选编排与封面由人工流程写入快照后靠合并机制保留，流水线本身不生产导读。快照分发（随包内置与联网拉取）由应用侧快照模块承担；应用拉取新快照时仍须校验版本与完整性，失败保留旧版。
