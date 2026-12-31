#!/usr/bin/env python3
"""snapshot.py 离线单元测试：纯本地，不联网。

运行（仓库根目录）：
  python3 -m unittest discover -s tools/snapshot-pipeline -v
或：
  cd tools/snapshot-pipeline && python3 -m unittest -v
"""

import json
import os
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import snapshot
from snapshot import DAY_MS

NOW = 1_800_000_000_000  # 固定时刻，保证可复算


def make_repo(full_name, star, created_days_ago=3000, pushed_days_ago=10,
              channel_id="ai", **extra):
    repo = {
        "fullName": full_name,
        "name": full_name.split("/")[1],
        "ownerLogin": full_name.split("/")[0],
        "ownerAvatarUrl": "https://example.com/avatar.png",
        "htmlUrl": f"https://github.com/{full_name}",
        "description": "示例项目",
        "language": "Python",
        "topics": [],
        "starCount": star,
        "forkCount": 10,
        "openIssueCount": 1,
        "licenseName": "MIT",
        "homepageUrl": None,
        "defaultBranch": "main",
        "isArchived": False,
        "isFork": False,
        "createdAtEpochMs": NOW - created_days_ago * DAY_MS,
        "pushedAtEpochMs": NOW - pushed_days_ago * DAY_MS,
        "updatedAtEpochMs": NOW - pushed_days_ago * DAY_MS,
        "channelId": channel_id,
        "isFeatured": False,
        "sortWeight": 0,
        "coverUrl": None,
        "guide": None,
    }
    repo.update(extra)
    return repo


def make_raw(full_name, star, created="2020-01-01T00:00:00Z",
             pushed="2026-12-20T00:00:00Z"):
    owner, name = full_name.split("/")
    return {
        "full_name": full_name,
        "name": name,
        "owner": {"login": owner, "avatar_url": "https://example.com/a.png"},
        "html_url": f"https://github.com/{full_name}",
        "description": "示例",
        "language": "Kotlin",
        "topics": ["android"],
        "stargazers_count": star,
        "forks_count": 5,
        "open_issues_count": 2,
        "license": {"spdx_id": "Apache-2.0"},
        "homepage": "",
        "default_branch": "main",
        "archived": False,
        "fork": False,
        "created_at": created,
        "pushed_at": pushed,
        "updated_at": pushed,
    }


class RankTest(unittest.TestCase):
    def test_total_sorted_by_star_desc(self):
        repos = [make_repo("a/low", 100), make_repo("b/high", 9000),
                 make_repo("c/mid", 5000)]
        ranks = snapshot.compute_ranks(repos, NOW)
        self.assertEqual(ranks["TOTAL"], ["b/high", "c/mid", "a/low"])

    def test_rising_requires_recent_and_star_threshold(self):
        repos = [
            make_repo("a/new-big", 2000, created_days_ago=100),
            make_repo("b/new-small", 999, created_days_ago=100),
            make_repo("c/old-big", 50000, created_days_ago=731),
            make_repo("d/edge", 1000, created_days_ago=730),
        ]
        rising = snapshot.compute_ranks(repos, NOW)["RISING"]
        self.assertEqual(rising, ["a/new-big", "d/edge"])

    def test_active_requires_recent_push_and_star_threshold(self):
        repos = [
            make_repo("a/active", 6000, pushed_days_ago=5),
            make_repo("b/stale", 60000, pushed_days_ago=91),
            make_repo("c/small", 4999, pushed_days_ago=5),
            make_repo("d/edge", 5000, pushed_days_ago=90),
        ]
        active = snapshot.compute_ranks(repos, NOW)["ACTIVE"]
        self.assertEqual(active, ["a/active", "d/edge"])

    def test_rank_shape_is_kind_to_full_names(self):
        ranks = snapshot.compute_ranks([make_repo("a/x", 10000)], NOW)
        self.assertEqual(set(ranks), {"TOTAL", "RISING", "ACTIVE"})
        self.assertEqual(ranks["TOTAL"], ["a/x"])


class ValidationTest(unittest.TestCase):
    def test_missing_key_fields_dropped_and_recorded(self):
        good = make_raw("a/good", 5000)
        no_name = make_raw("b/noname", 5000)
        no_name["full_name"] = None
        no_star = make_raw("c/nostar", 5000)
        no_star["stargazers_count"] = None
        bad_star = make_raw("d/badstar", 5000)
        bad_star["stargazers_count"] = "很多"

        def fake_fetch(query):
            return [good, no_name, no_star, bad_star]

        channels = [dict(snapshot.CHANNELS[0])]
        repos, dropped = snapshot.collect_candidates(fake_fetch, channels)
        self.assertEqual([r["fullName"] for r in repos], ["a/good"])
        self.assertEqual(len(dropped), 3)
        reasons = " ".join(p for d in dropped for p in d["problems"])
        self.assertIn("fullName", reasons)
        self.assertIn("starCount", reasons)

    def test_cross_channel_duplicate_kept_once(self):
        def fake_fetch(query):
            return [make_raw("a/dup", 5000)]

        repos, dropped = snapshot.collect_candidates(fake_fetch)
        self.assertEqual(len(repos), 1)
        self.assertEqual(dropped, [])


class GenerateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.out = os.path.join(self.tmp.name, "content", "snapshot.json")

    def tearDown(self):
        self.tmp.cleanup()

    def write_old(self, obj):
        os.makedirs(os.path.dirname(self.out), exist_ok=True)
        with open(self.out, "w", encoding="utf-8") as fh:
            json.dump(obj, fh, ensure_ascii=False)

    def read_out(self):
        with open(self.out, encoding="utf-8") as fh:
            return json.load(fh)

    def test_generate_writes_snapshot_shape(self):
        def fake_fetch(query):
            return [make_raw("a/one", 8000), make_raw("b/two", 3000)]

        report = snapshot.generate_snapshot(self.out, fetch_page=fake_fetch,
                                            now_ms=NOW)
        data = self.read_out()
        self.assertEqual(data["version"], 1)
        self.assertTrue(data["batch"].startswith("snapshot-"))
        self.assertEqual(data["generatedAtEpochMs"], NOW)
        self.assertEqual(len(data["channels"]), len(snapshot.CHANNELS))
        self.assertEqual(report["repoCount"], 2)
        self.assertTrue(data["ranks"])

    def test_fetch_failure_keeps_old_snapshot(self):
        old = {"version": 1, "batch": "snapshot-old", "repos": []}
        self.write_old(old)
        before = pathlib.Path(self.out).read_bytes()

        def failing_fetch(query):
            raise snapshot.SnapshotError("模拟限额 HTTP 403")

        with self.assertRaises(snapshot.SnapshotError):
            snapshot.generate_snapshot(self.out, fetch_page=failing_fetch,
                                       now_ms=NOW)
        self.assertEqual(pathlib.Path(self.out).read_bytes(), before)

    def test_empty_pool_keeps_old_snapshot(self):
        self.write_old({"version": 1, "batch": "snapshot-old", "repos": []})
        before = pathlib.Path(self.out).read_bytes()
        with self.assertRaises(snapshot.SnapshotError):
            snapshot.generate_snapshot(self.out,
                                       fetch_page=lambda q: [],
                                       now_ms=NOW)
        self.assertEqual(pathlib.Path(self.out).read_bytes(), before)

    def test_guide_and_editorial_fields_merged_from_old(self):
        guide = {"source": "HUMAN", "title": "中文标题", "oneLiner": "一句导读",
                 "body": "正文", "writtenAtEpochMs": NOW - DAY_MS}
        old_repo = make_repo("a/one", 100, channel_id="devtools",
                             isFeatured=True, sortWeight=90,
                             coverUrl="https://example.com/cover.png",
                             guide=guide)
        self.write_old({"version": 1, "batch": "snapshot-old",
                        "repos": [old_repo]})

        def fake_fetch(query):
            return [make_raw("a/one", 9999)]

        snapshot.generate_snapshot(self.out, fetch_page=fake_fetch, now_ms=NOW)
        repo = self.read_out()["repos"][0]
        self.assertEqual(repo["starCount"], 9999)       # 元数据用新抓取的
        self.assertEqual(repo["guide"], guide)           # 导读保留
        self.assertEqual(repo["channelId"], "devtools")
        self.assertTrue(repo["isFeatured"])
        self.assertEqual(repo["sortWeight"], 90)
        self.assertEqual(repo["coverUrl"], "https://example.com/cover.png")

    def test_featured_old_repo_retained_when_not_refetched(self):
        guide = {"source": "HUMAN", "title": "题", "oneLiner": "句",
                 "body": "文", "writtenAtEpochMs": NOW}
        old_repo = make_repo("old/curated", 1234, isFeatured=True, guide=guide)
        plain_old = make_repo("old/plain", 2222)
        self.write_old({"version": 1, "batch": "snapshot-old",
                        "repos": [old_repo, plain_old]})

        snapshot.generate_snapshot(
            self.out, fetch_page=lambda q: [make_raw("new/one", 5000)],
            now_ms=NOW)
        names = [r["fullName"] for r in self.read_out()["repos"]]
        self.assertIn("old/curated", names)   # 人工精选不因候选池波动消失
        self.assertNotIn("old/plain", names)  # 无导读非精选的旧条目不保留


class StarDiffTest(unittest.TestCase):
    def record(self, name, star, days_ago):
        return {"fullName": name, "starCount": star,
                "recordedAtEpochMs": NOW - days_ago * DAY_MS}

    def test_diff_windows_and_ranking(self):
        records = [
            self.record("a/grow", 1000, 7),
            self.record("a/grow", 1100, 3),
            self.record("a/grow", 1150, 1),
            self.record("a/grow", 1200, 0),
            self.record("b/grow", 2000, 7),
            self.record("b/grow", 2010, 1),
            self.record("b/grow", 2050, 0),
        ]
        result = snapshot.compute_star_diff(records, NOW)
        entries = {e["fullName"]: e for e in result["entries"]}
        self.assertEqual(entries["a/grow"]["diffs"]["1"]["delta"], 50)
        self.assertEqual(entries["a/grow"]["diffs"]["3"]["delta"], 100)
        self.assertEqual(entries["a/grow"]["diffs"]["7"]["delta"], 200)
        self.assertEqual(entries["a/grow"]["gaps"], [])
        self.assertEqual(result["rankings"]["1"][0]["fullName"], "a/grow")
        self.assertEqual(result["rankings"]["7"][0]["delta"], 200)

    def test_gap_window_is_null_and_marked(self):
        records = [self.record("a/new", 1000, 1),
                   self.record("a/new", 1030, 0)]
        result = snapshot.compute_star_diff(records, NOW)
        entry = result["entries"][0]
        self.assertEqual(entry["diffs"]["1"]["delta"], 30)
        self.assertIsNone(entry["diffs"]["3"])
        self.assertIsNone(entry["diffs"]["7"])
        self.assertEqual(entry["gaps"], [3, 7])
        self.assertEqual(result["rankings"]["7"], [])

    def test_suspicious_drop_excluded_from_ranking(self):
        records = [
            self.record("a/drop", 10000, 1),
            self.record("a/drop", 9000, 0),   # 倒退 10% > 5%
            self.record("b/ok", 1000, 1),
            self.record("b/ok", 1010, 0),
        ]
        result = snapshot.compute_star_diff(records, NOW)
        entries = {e["fullName"]: e for e in result["entries"]}
        self.assertTrue(entries["a/drop"]["suspicious"])
        self.assertTrue(entries["a/drop"]["suspiciousReasons"])
        ranked = [r["fullName"] for r in result["rankings"]["1"]]
        self.assertEqual(ranked, ["b/ok"])

    def test_suspicious_single_day_surge_excluded(self):
        records = [
            self.record("a/surge", 1000, 1),
            self.record("a/surge", 1600, 0),  # 单日暴涨 60% > 50%
        ]
        result = snapshot.compute_star_diff(records, NOW)
        self.assertTrue(result["entries"][0]["suspicious"])
        self.assertEqual(result["rankings"]["1"], [])

    def test_gradual_growth_over_week_not_suspicious(self):
        records = [
            self.record("a/steady", 1000, 7),
            self.record("a/steady", 1600, 0),  # 7 天涨 60%，非单日暴涨
        ]
        result = snapshot.compute_star_diff(records, NOW)
        self.assertFalse(result["entries"][0]["suspicious"])
        self.assertEqual(result["entries"][0]["diffs"]["7"]["delta"], 600)

    def test_record_and_load_history_roundtrip(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "star-history.jsonl")
            records = snapshot.star_records(
                [make_repo("a/one", 100), make_repo("b/two", 200)], NOW)
            snapshot.append_star_history(path, records)
            snapshot.append_star_history(path, records)
            loaded = snapshot.load_star_history(path)
            self.assertEqual(len(loaded), 4)
            self.assertEqual(loaded[0]["fullName"], "a/one")


class GrowthTest(unittest.TestCase):
    """W2-10：涨星写入快照 growth 字段与 STAR_GROWTH 榜。"""

    def history(self, full_name, points):
        return [{"fullName": full_name, "starCount": star,
                 "recordedAtEpochMs": NOW - days * DAY_MS}
                for days, star in points]

    def test_apply_growth_complete_windows(self):
        snap = snapshot.build_snapshot(
            [make_repo("a/one", 1700), make_repo("b/two", 1050)], NOW)
        records = (
            self.history("a/one", [(7, 1000), (3, 1400), (1, 1600)])
            + self.history("b/two", [(7, 1000), (3, 1020), (1, 1040)]))
        enriched = snapshot.apply_growth(snap, records, NOW)
        by_name = {r["fullName"]: r for r in enriched["repos"]}
        self.assertEqual(by_name["a/one"]["growth"],
                         {"delta1d": 100, "delta3d": 300, "delta7d": 700,
                          "dataInsufficient": False})
        self.assertEqual(enriched["ranks"]["STAR_GROWTH"], ["a/one", "b/two"])
        # 纯函数：入参不被改动
        self.assertNotIn("STAR_GROWTH", snap["ranks"])

    def test_apply_growth_insufficient_window(self):
        snap = snapshot.build_snapshot([make_repo("a/one", 1100)], NOW)
        records = self.history("a/one", [(1, 1000)])
        enriched = snapshot.apply_growth(snap, records, NOW)
        growth = enriched["repos"][0]["growth"]
        self.assertEqual(growth["delta1d"], 100)
        self.assertIsNone(growth["delta3d"])
        self.assertIsNone(growth["delta7d"])
        self.assertTrue(growth["dataInsufficient"])
        # 7 天窗口不完整不入榜，也不写空榜
        self.assertNotIn("STAR_GROWTH", enriched["ranks"])

    def test_apply_growth_no_history(self):
        snap = snapshot.build_snapshot([make_repo("a/one", 1100)], NOW)
        enriched = snapshot.apply_growth(snap, [], NOW)
        self.assertTrue(enriched["repos"][0]["growth"]["dataInsufficient"])
        self.assertNotIn("STAR_GROWTH", enriched["ranks"])

    def test_apply_growth_suspicious_excluded(self):
        snap = snapshot.build_snapshot([make_repo("a/one", 500)], NOW)
        records = self.history("a/one", [(7, 1000), (3, 900), (1, 600)])
        enriched = snapshot.apply_growth(snap, records, NOW)
        growth = enriched["repos"][0]["growth"]
        self.assertIsNone(growth["delta7d"])
        self.assertTrue(growth["dataInsufficient"])
        self.assertNotIn("STAR_GROWTH", enriched["ranks"])

    def test_generate_writes_growth_from_history(self):
        with tempfile.TemporaryDirectory() as tmp:
            history_path = os.path.join(tmp, "star-history.jsonl")
            records = []
            for channel in snapshot.CHANNELS:
                records += self.history(
                    "a/one", [(7, 1000), (3, 1400), (1, 1600)])
                break
            snapshot.append_star_history(history_path, records)
            out = os.path.join(tmp, "snapshot.json")
            report = snapshot.generate_snapshot(
                out,
                fetch_page=lambda q: [make_raw("a/one", 1700)],
                now_ms=NOW,
                history_path=history_path)
            self.assertEqual(report["growthRankCount"], 1)
            written = json.loads(pathlib.Path(out).read_text("utf-8"))
            self.assertEqual(written["repos"][0]["growth"]["delta7d"], 700)
            self.assertEqual(written["ranks"]["STAR_GROWTH"], ["a/one"])


if __name__ == "__main__":
    unittest.main()
