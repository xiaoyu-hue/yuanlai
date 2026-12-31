#!/usr/bin/env python3
"""源来快照生成流水线一期版（T-015 快照生成 / T-021 涨星差分）。

仅用 Python 标准库。抓取走 GitHub 官方搜索接口：默认未登录；
环境变量 GITHUB_TOKEN 存在时带令牌请求以提高限额（令牌只从环境读取，
不硬编码、不写入任何产物或日志）。定时任务中由 GitHub Actions 注入
内置 GITHUB_TOKEN。

子命令：
  generate      按频道搜索抓取候选项目，生成 snapshot.json；
                输出目录已有旧 snapshot.json 时合并保留人工导读等编辑字段；
                抓取或校验失败时保留上一版不覆盖，退出码非零。
  record-stars  把快照候选池 Star 数追加记录到 star-history.jsonl。
  diff          按 1 / 3 / 7 天窗口计算涨星差分，输出 JSON。
  enrich-growth 把 star-history.jsonl 的 1 / 3 / 7 天涨星写入已有快照
                （每项目 growth 字段与 STAR_GROWTH 榜），窗口不完整时
                对应增量为 null 并标记 dataInsufficient，不入榜。

榜单口径（与 README 一致，界面须明示）：
  TOTAL   候选池内按 Star 数降序；
  RISING  近 2 年（730 天）创建且 Star >= 1000，按 Star 数降序；
  ACTIVE  近 90 天有推送且 Star >= 5000，按 Star 数降序。
候选池为各频道搜索结果的并集，不是全站排名。

探针期模式（--probe / --from-cache / --verify / --pin-probe）已由本版
子命令取代；探针结论见 docs/probes/P-02-rate-limit.md 与
docs/probes/P-03-snapshot-pipeline.md。
"""

import argparse
import copy
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone

API = "https://api.github.com"
USER_AGENT = "YuanlaiSnapshot/1.0"
SNAPSHOT_VERSION = 1
DAY_MS = 86_400_000

# 频道与发现页一致（app DiscoverScreen 频道清单，去掉「全部」）。
# query 为 GitHub 搜索语法；每频道取 Star 最高的一页作为候选。
CHANNELS = [
    {"id": "android", "name": "安卓应用", "sortOrder": 1,
     "query": "topic:android-app stars:>500"},
    {"id": "tools", "name": "效率工具", "sortOrder": 2,
     "query": "topic:productivity stars:>1000"},
    {"id": "devtools", "name": "开发工具", "sortOrder": 3,
     "query": "topic:developer-tools stars:>1000"},
    {"id": "selfhost", "name": "自托管", "sortOrder": 4,
     "query": "topic:self-hosted stars:>1000"},
    {"id": "ai", "name": "人工智能", "sortOrder": 5,
     "query": "topic:artificial-intelligence stars:>2000"},
    {"id": "life", "name": "生活娱乐", "sortOrder": 6,
     "query": "topic:entertainment stars:>1000"},
]
CHANNEL_IDS = {c["id"] for c in CHANNELS}
PER_CHANNEL = 30
RANK_LIMIT = 30

# 编辑字段：抓取不产生，合并旧快照时保留（人工导读、频道归属、精选与权重）。
EDITORIAL_FIELDS = ("guide", "channelId", "isFeatured", "sortWeight", "coverUrl")

RANK_METHODOLOGY = {
    "TOTAL": "候选池内按 Star 数降序（候选池为各频道热门项目并集，非全站排名）",
    "RISING": "近 2 年创建且 Star 不少于 1000 的候选项目，按 Star 数降序",
    "ACTIVE": "近 90 天有推送且 Star 不少于 5000 的候选项目，按 Star 数降序",
}


class SnapshotError(Exception):
    """生成失败：调用方须保留上一版文件，不覆盖。"""


def now_epoch_ms():
    return int(time.time() * 1000)


def parse_iso_ms(value):
    """GitHub ISO8601 时间（如 2026-12-27T01:02:03Z）转 epoch 毫秒；无效返回 None。"""
    if not isinstance(value, str) or not value:
        return None
    try:
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return int(dt.timestamp() * 1000)


# ---------------------------------------------------------------------------
# 抓取（网络层，可注入假函数做离线测试）
# ---------------------------------------------------------------------------

class GitHubClient:
    """GitHub 搜索接口客户端。未登录搜索限额 10 次/分钟，登录后 30 次/分钟，
    据此控制相邻请求间隔；遇 403 / 429 立即失败，不重试撞限额。"""

    def __init__(self, token=None, min_interval=None, opener=None):
        self.token = token or os.environ.get("GITHUB_TOKEN") or None
        if min_interval is None:
            min_interval = 2.1 if self.token else 6.5
        self.min_interval = min_interval
        self._opener = opener or urllib.request.urlopen
        self._last_at = None
        self.request_count = 0

    def search_repositories(self, query, per_page=PER_CHANNEL):
        if self._last_at is not None:
            wait = self.min_interval - (time.monotonic() - self._last_at)
            if wait > 0:
                time.sleep(wait)
        params = urllib.parse.urlencode(
            {"q": query, "sort": "stars", "order": "desc", "per_page": per_page})
        headers = {
            "Accept": "application/vnd.github+json",
            "User-Agent": USER_AGENT,
            "X-GitHub-Api-Version": "2022-11-28",
        }
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        req = urllib.request.Request(
            f"{API}/search/repositories?{params}", headers=headers, method="GET")
        self.request_count += 1
        try:
            with self._opener(req, timeout=30) as resp:
                body = resp.read()
        except urllib.error.HTTPError as e:
            detail = ""
            try:
                detail = (json.loads(e.read().decode("utf-8")) or {}).get("message", "")
            except Exception:
                pass
            if e.code in (403, 429):
                raise SnapshotError(
                    f"GitHub 接口限额或拒绝访问（HTTP {e.code}）{detail}，停止抓取")
            raise SnapshotError(f"GitHub 接口返回 HTTP {e.code} {detail}")
        except (urllib.error.URLError, OSError) as e:
            raise SnapshotError(f"网络请求失败：{e}")
        finally:
            self._last_at = time.monotonic()
        try:
            data = json.loads(body.decode("utf-8"))
        except (ValueError, UnicodeDecodeError) as e:
            raise SnapshotError(f"GitHub 接口响应不是有效 JSON：{e}")
        items = data.get("items") if isinstance(data, dict) else None
        if not isinstance(items, list):
            raise SnapshotError("GitHub 搜索响应缺少 items 数组")
        return items


# ---------------------------------------------------------------------------
# 归一化与字段完整性校验（纯函数）
# ---------------------------------------------------------------------------

def normalize_raw(raw, channel_id):
    """搜索接口原始条目 -> 快照 repos 条目（camelCase，与应用模型对齐）。"""
    owner = raw.get("owner") or {}
    lic = raw.get("license") or {}
    return {
        "fullName": raw.get("full_name"),
        "name": raw.get("name"),
        "ownerLogin": owner.get("login"),
        "ownerAvatarUrl": owner.get("avatar_url"),
        "htmlUrl": raw.get("html_url"),
        "description": raw.get("description"),
        "language": raw.get("language"),
        "topics": raw.get("topics") or [],
        "starCount": raw.get("stargazers_count"),
        "forkCount": raw.get("forks_count"),
        "openIssueCount": raw.get("open_issues_count"),
        "licenseName": lic.get("spdx_id"),
        "homepageUrl": raw.get("homepage") or None,
        "defaultBranch": raw.get("default_branch"),
        "isArchived": bool(raw.get("archived")),
        "isFork": bool(raw.get("fork")),
        "createdAtEpochMs": parse_iso_ms(raw.get("created_at")),
        "pushedAtEpochMs": parse_iso_ms(raw.get("pushed_at")),
        "updatedAtEpochMs": parse_iso_ms(raw.get("updated_at")),
        "channelId": channel_id,
        "isFeatured": False,
        "sortWeight": 0,
        "coverUrl": None,
        "guide": None,
        "growth": None,
    }


def validate_repo(repo):
    """关键字段完整性校验，返回问题列表；空列表表示可用。"""
    problems = []
    full_name = repo.get("fullName")
    if not isinstance(full_name, str) or full_name.count("/") != 1 \
            or any(ch.isspace() for ch in full_name) \
            or not all(full_name.split("/")):
        problems.append("fullName 缺失或格式不正确")
    star = repo.get("starCount")
    if isinstance(star, bool) or not isinstance(star, int) or star < 0:
        problems.append("starCount 缺失或不是非负整数")
    for field in ("name", "ownerLogin", "htmlUrl"):
        if not isinstance(repo.get(field), str) or not repo[field]:
            problems.append(f"{field} 缺失")
    if repo.get("channelId") not in CHANNEL_IDS:
        problems.append("channelId 不在频道清单内")
    return problems


def collect_candidates(fetch_page, channels=CHANNELS):
    """按频道抓取并去重。fetch_page(query) -> 原始条目列表，可注入假函数。
    返回 (repos, dropped)；dropped 记录被丢弃条目与原因。抓取异常向上抛。"""
    repos, dropped, seen = [], [], set()
    for channel in channels:
        for raw in fetch_page(channel["query"]):
            repo = normalize_raw(raw, channel["id"])
            problems = validate_repo(repo)
            if problems:
                dropped.append({"fullName": repo.get("fullName"),
                                "channelId": channel["id"],
                                "problems": problems})
                continue
            if repo["fullName"] in seen:
                continue  # 跨频道重复：保留先到频道的归属，旧快照编辑字段随后覆盖
            seen.add(repo["fullName"])
            repos.append(repo)
    return repos, dropped


# ---------------------------------------------------------------------------
# 编辑字段合并与榜单（纯函数）
# ---------------------------------------------------------------------------

def merge_editorial(new_repos, old_snapshot):
    """合并旧快照编辑字段：guide / channelId / isFeatured / sortWeight / coverUrl
    以旧版为准，元数据用新抓取的。旧版中带导读或精选、但本轮未抓到的项目
    予以保留（元数据为上一版），避免人工精选内容因候选池波动消失。"""
    if not old_snapshot:
        return new_repos
    old_by_name = {}
    for old in old_snapshot.get("repos") or []:
        if isinstance(old, dict) and isinstance(old.get("fullName"), str):
            old_by_name[old["fullName"]] = old
    merged, seen = [], set()
    for repo in new_repos:
        repo = dict(repo)
        old = old_by_name.get(repo["fullName"])
        if old:
            for field in EDITORIAL_FIELDS:
                if old.get(field) is not None:
                    repo[field] = copy.deepcopy(old[field])
        seen.add(repo["fullName"])
        merged.append(repo)
    for full_name, old in old_by_name.items():
        if full_name in seen:
            continue
        if old.get("guide") is not None or old.get("isFeatured"):
            if not validate_repo(old):
                merged.append(copy.deepcopy(old))
    return merged


def compute_ranks(repos, now_ms, limit=RANK_LIMIT):
    """一期三榜。返回 kind 到 fullName 列表的映射，与应用快照格式对齐。"""
    def by_star(candidates):
        return sorted(candidates,
                      key=lambda r: (-r["starCount"], r["fullName"]))[:limit]

    pools = {
        "TOTAL": list(repos),
        "RISING": [r for r in repos
                   if r["starCount"] >= 1000
                   and r.get("createdAtEpochMs") is not None
                   and now_ms - r["createdAtEpochMs"] <= 730 * DAY_MS],
        "ACTIVE": [r for r in repos
                   if r["starCount"] >= 5000
                   and r.get("pushedAtEpochMs") is not None
                   and now_ms - r["pushedAtEpochMs"] <= 90 * DAY_MS],
    }
    # 应用侧格式：{"TOTAL": [fullName, ...], "RISING": [...], "ACTIVE": [...]}
    # 口径文案由应用生成，流水线只输出排序结果。
    return {
        kind: [repo["fullName"] for repo in by_star(pools[kind])]
        for kind in ("TOTAL", "RISING", "ACTIVE")
    }


def build_snapshot(repos, now_ms):
    stamp = datetime.fromtimestamp(now_ms / 1000, tz=timezone.utc)
    ordered = sorted(
        repos,
        key=lambda r: (not r.get("isFeatured"), -r.get("sortWeight", 0),
                       -r["starCount"], r["fullName"]))
    return {
        "version": SNAPSHOT_VERSION,
        "batch": "snapshot-" + stamp.strftime("%Y%m%dT%H%M%SZ"),
        "generatedAtEpochMs": now_ms,
        "channels": [{"id": c["id"], "name": c["name"]} for c in CHANNELS],
        "repos": ordered,
        "ranks": compute_ranks(ordered, now_ms),
    }


# ---------------------------------------------------------------------------
# 文件读写
# ---------------------------------------------------------------------------

def atomic_write_json(path, obj):
    data = json.dumps(obj, ensure_ascii=False, indent=2).encode("utf-8") + b"\n"
    directory = os.path.dirname(os.path.abspath(path))
    os.makedirs(directory, exist_ok=True)
    tmp = os.path.join(directory, f".{os.path.basename(path)}.tmp-{os.getpid()}")
    with open(tmp, "wb") as fh:
        fh.write(data)
        fh.flush()
        os.fsync(fh.fileno())
    os.replace(tmp, path)
    return len(data)


def load_json_file(path, what):
    try:
        with open(path, "rb") as fh:
            return json.loads(fh.read().decode("utf-8"))
    except FileNotFoundError:
        return None
    except (OSError, ValueError, UnicodeDecodeError) as e:
        raise SnapshotError(f"{what} 读取失败（{path}）：{e}")


def generate_snapshot(out_path, fetch_page=None, now_ms=None, history_path=None):
    """生成快照并原子写入。任何失败抛 SnapshotError 且不触碰旧文件。
    返回报告 dict（含 dropped 明细）。"""
    now_ms = now_epoch_ms() if now_ms is None else now_ms
    if fetch_page is None:
        fetch_page = GitHubClient().search_repositories
    old_snapshot = load_json_file(out_path, "旧快照")
    if old_snapshot is not None and not isinstance(old_snapshot, dict):
        raise SnapshotError(f"旧快照格式不正确（{out_path}），保留不覆盖")
    repos, dropped = collect_candidates(fetch_page)
    if not repos:
        raise SnapshotError("候选池为空（抓取结果全部被校验丢弃或无结果）")
    repos = merge_editorial(repos, old_snapshot)
    snapshot = build_snapshot(repos, now_ms)
    if history_path:
        records = load_star_history(history_path)
        snapshot = apply_growth(snapshot, records, now_ms)
    size = atomic_write_json(out_path, snapshot)
    return {"path": out_path, "batch": snapshot["batch"], "bytes": size,
            "repoCount": len(snapshot["repos"]),
            "rankCount": sum(len(v) for v in snapshot["ranks"].values()),
            "growthRankCount": len(snapshot["ranks"].get("STAR_GROWTH", [])),
            "dropped": dropped}


# ---------------------------------------------------------------------------
# T-021 涨星差分（纯函数 + JSONL 读写）
# ---------------------------------------------------------------------------

def star_records(repos, now_ms):
    return [{"fullName": r["fullName"], "starCount": r["starCount"],
             "recordedAtEpochMs": now_ms}
            for r in repos if not validate_repo(r)]


def append_star_history(path, records):
    directory = os.path.dirname(os.path.abspath(path))
    os.makedirs(directory, exist_ok=True)
    with open(path, "a", encoding="utf-8") as fh:
        for record in records:
            fh.write(json.dumps(record, ensure_ascii=False) + "\n")
        fh.flush()
        os.fsync(fh.fileno())
    return len(records)


def load_star_history(path):
    records = []
    try:
        with open(path, encoding="utf-8") as fh:
            lines = fh.readlines()
    except FileNotFoundError:
        return records
    except OSError as e:
        raise SnapshotError(f"Star 历史读取失败（{path}）：{e}")
    for lineno, line in enumerate(lines, start=1):
        line = line.strip()
        if not line:
            continue
        try:
            record = json.loads(line)
        except ValueError:
            raise SnapshotError(f"Star 历史第 {lineno} 行不是有效 JSON（{path}）")
        if not isinstance(record, dict) \
                or not isinstance(record.get("fullName"), str) \
                or isinstance(record.get("starCount"), bool) \
                or not isinstance(record.get("starCount"), int) \
                or not isinstance(record.get("recordedAtEpochMs"), int):
            raise SnapshotError(f"Star 历史第 {lineno} 行字段不完整（{path}）")
        records.append(record)
    return records


def _suspicious_reasons(series):
    """异常值拦截：相邻记录 Star 倒退超过 5%，或约一日内暴涨超过 50%。
    series 为按时间升序的记录列表。"""
    reasons = []
    for prev, cur in zip(series, series[1:]):
        base = prev["starCount"]
        if base <= 0:
            continue
        change = cur["starCount"] - base
        elapsed_days = (cur["recordedAtEpochMs"] - prev["recordedAtEpochMs"]) / DAY_MS
        if change < -0.05 * base:
            reasons.append(
                f"Star 倒退 {abs(change)}（{abs(change) / base:.1%}），超过 5% 阈值")
        elif elapsed_days <= 1.5 and change > 0.5 * base:
            reasons.append(
                f"约一日内暴涨 {change}（{change / base:.1%}），超过 50% 阈值")
    return reasons


def compute_star_diff(records, now_ms, windows=(1, 3, 7)):
    """按窗口计算涨星差分（纯函数）。

    每项目以最新一条记录为当前值；窗口基准取目标时刻（当前时刻减窗口天数）
    前后容差内最接近目标的一条记录：允许早至目标前 1 天、晚至目标后 12 小时
    （容忍定时任务时刻漂移）。窗口内无记录时该窗口为 null 并在 gaps 标注。
    异常项目标记 suspicious 并排除出 rankings，但差分明细仍保留供复核。
    """
    by_name = {}
    for record in records:
        by_name.setdefault(record["fullName"], []).append(record)
    entries = []
    rankings = {str(w): [] for w in windows}
    for full_name in sorted(by_name):
        series = sorted(by_name[full_name],
                        key=lambda r: r["recordedAtEpochMs"])
        current = series[-1]
        reasons = _suspicious_reasons(series)
        diffs, gaps = {}, []
        for window in windows:
            target = now_ms - window * DAY_MS
            candidates = [r for r in series[:-1]
                           if target - DAY_MS <= r["recordedAtEpochMs"]
                           <= target + DAY_MS // 2]
            if not candidates:
                diffs[str(window)] = None
                gaps.append(window)
                continue
            baseline = min(candidates,
                           key=lambda r: abs(r["recordedAtEpochMs"] - target))
            delta = current["starCount"] - baseline["starCount"]
            diffs[str(window)] = {
                "delta": delta,
                "baselineStarCount": baseline["starCount"],
                "baselineRecordedAtEpochMs": baseline["recordedAtEpochMs"],
            }
            if not reasons:
                rankings[str(window)].append(
                    {"fullName": full_name, "delta": delta})
        entries.append({
            "fullName": full_name,
            "currentStarCount": current["starCount"],
            "currentRecordedAtEpochMs": current["recordedAtEpochMs"],
            "diffs": diffs,
            "gaps": gaps,
            "suspicious": bool(reasons),
            "suspiciousReasons": reasons,
        })
    for window in windows:
        ordered = sorted(rankings[str(window)],
                         key=lambda e: (-e["delta"], e["fullName"]))
        rankings[str(window)] = [
            {"position": i, "fullName": e["fullName"], "delta": e["delta"]}
            for i, e in enumerate(ordered, start=1)]
    return {
        "generatedAtEpochMs": now_ms,
        "windowsDays": list(windows),
        "methodology": "候选池内 Star 数在 1 / 3 / 7 天窗口的差值；"
                       "窗口内无记录不入榜并标注缺口；"
                       "倒退超过 5% 或单日暴涨超过 50% 标记异常不入榜",
        "entries": entries,
        "rankings": rankings,
    }


def apply_growth(snapshot, records, now_ms, limit=RANK_LIMIT):
    """把涨星差分写入快照（纯函数，返回新快照，不改入参）。

    当前值以快照内 starCount 为准（与历史记录合成后计算），
    每项目写 growth{delta1d, delta3d, delta7d, dataInsufficient}：
    窗口无基准记录时增量为 null 且 dataInsufficient 为真；
    异常项目（倒退或暴涨超阈值）增量全部置 null 并标记数据不足。
    STAR_GROWTH 榜按 7 天增量排序，仅含窗口完整且非异常项目；
    无合格项目时不写该榜（应用侧不展示空榜冒充数据）。
    旧快照无 growth 字段时应用侧按可选字段兼容，本函数只做增量写入。
    """
    snapshot = copy.deepcopy(snapshot)
    repos = snapshot.get("repos") or []
    current = [{"fullName": r["fullName"], "starCount": r["starCount"],
                "recordedAtEpochMs": now_ms}
               for r in repos if not validate_repo(r)]
    diff = compute_star_diff(list(records) + current, now_ms)
    entries = {e["fullName"]: e for e in diff["entries"]}
    for repo in repos:
        entry = entries.get(repo.get("fullName"))
        if entry is None or entry["suspicious"]:
            repo["growth"] = {"delta1d": None, "delta3d": None,
                              "delta7d": None, "dataInsufficient": True}
            continue
        deltas = {}
        for window, field in ((1, "delta1d"), (3, "delta3d"), (7, "delta7d")):
            item = entry["diffs"].get(str(window))
            deltas[field] = item["delta"] if item else None
        deltas["dataInsufficient"] = bool(entry["gaps"])
        repo["growth"] = deltas
    in_snapshot = {r["fullName"] for r in repos}
    growth_rank = [e["fullName"] for e in diff["rankings"].get("7", [])
                   if e["fullName"] in in_snapshot][:limit]
    ranks = dict(snapshot.get("ranks") or {})
    if growth_rank:
        ranks["STAR_GROWTH"] = growth_rank
    else:
        ranks.pop("STAR_GROWTH", None)
    snapshot["ranks"] = ranks
    return snapshot


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def cmd_generate(args):
    try:
        report = generate_snapshot(args.out, history_path=args.history)
    except SnapshotError as e:
        print(f"生成失败，保留上一版快照不覆盖：{e}", file=sys.stderr)
        return 2
    for item in report.pop("dropped"):
        print(f"丢弃条目 {item['fullName']}（频道 {item['channelId']}）："
              f"{'；'.join(item['problems'])}", file=sys.stderr)
    print(json.dumps(report, ensure_ascii=False))
    return 0


def cmd_record_stars(args):
    snapshot = load_json_file(args.snapshot, "快照")
    if not isinstance(snapshot, dict) or not isinstance(snapshot.get("repos"), list):
        print(f"记录失败：快照不存在或格式不正确（{args.snapshot}）", file=sys.stderr)
        return 2
    records = star_records(snapshot["repos"], now_epoch_ms())
    if not records:
        print("记录失败：快照中没有可记录的项目", file=sys.stderr)
        return 2
    count = append_star_history(args.out, records)
    print(json.dumps({"path": args.out, "appended": count}, ensure_ascii=False))
    return 0


def cmd_diff(args):
    try:
        records = load_star_history(args.history)
    except SnapshotError as e:
        print(f"差分失败：{e}", file=sys.stderr)
        return 2
    result = compute_star_diff(records, now_epoch_ms())
    if args.out:
        atomic_write_json(args.out, result)
        print(json.dumps({"path": args.out,
                          "entries": len(result["entries"])},
                         ensure_ascii=False))
    else:
        print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


def cmd_enrich_growth(args):
    snapshot = load_json_file(args.snapshot, "快照")
    if not isinstance(snapshot, dict) or not isinstance(snapshot.get("repos"), list):
        print(f"写入失败：快照不存在或格式不正确（{args.snapshot}）", file=sys.stderr)
        return 2
    try:
        records = load_star_history(args.history)
    except SnapshotError as e:
        print(f"写入失败：{e}", file=sys.stderr)
        return 2
    enriched = apply_growth(snapshot, records, now_epoch_ms())
    atomic_write_json(args.snapshot, enriched)
    print(json.dumps(
        {"path": args.snapshot,
         "growthRankCount": len(enriched["ranks"].get("STAR_GROWTH", []))},
        ensure_ascii=False))
    return 0


def build_parser():
    parser = argparse.ArgumentParser(
        prog="snapshot.py",
        description="源来快照生成流水线一期版（T-015 / T-021）")
    sub = parser.add_subparsers(dest="command", required=True)

    p_gen = sub.add_parser("generate", help="抓取候选项目并生成 snapshot.json")
    p_gen.add_argument("--out", default="content/snapshot.json",
                       help="输出路径（默认 content/snapshot.json）；"
                            "同路径旧版的导读等编辑字段会被合并保留")
    p_gen.add_argument("--history", default="content/star-history.jsonl",
                       help="Star 历史路径，存在时计算涨星并写入快照"
                            "（默认 content/star-history.jsonl）")
    p_gen.set_defaults(func=cmd_generate)

    p_rec = sub.add_parser("record-stars",
                           help="把快照候选池 Star 数追加到 star-history.jsonl")
    p_rec.add_argument("--snapshot", default="content/snapshot.json",
                       help="快照路径（默认 content/snapshot.json）")
    p_rec.add_argument("--out", default="content/star-history.jsonl",
                       help="历史文件路径（默认 content/star-history.jsonl）")
    p_rec.set_defaults(func=cmd_record_stars)

    p_diff = sub.add_parser("diff", help="按 1 / 3 / 7 天窗口计算涨星差分")
    p_diff.add_argument("--history", default="content/star-history.jsonl",
                        help="历史文件路径（默认 content/star-history.jsonl）")
    p_diff.add_argument("--out", default=None,
                        help="输出路径；不指定时打印到标准输出")
    p_diff.set_defaults(func=cmd_diff)

    p_enrich = sub.add_parser(
        "enrich-growth", help="把涨星差分写入已有快照的 growth 字段与榜单")
    p_enrich.add_argument("--snapshot", default="content/snapshot.json",
                          help="快照路径（默认 content/snapshot.json）")
    p_enrich.add_argument("--history", default="content/star-history.jsonl",
                          help="历史文件路径（默认 content/star-history.jsonl）")
    p_enrich.set_defaults(func=cmd_enrich_growth)
    return parser


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    # 兼容 --record-stars / --diff 写法
    argv = [{"--record-stars": "record-stars", "--diff": "diff"}.get(a, a)
            for a in argv]
    args = build_parser().parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
