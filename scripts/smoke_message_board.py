#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
留言板（API-C-031）冒烟脚本 —— 2026-10-20 修复「零留言活动整块留言板消失」的验收

## 这个脚本守的是什么
详情页留言板区块的显示门曾经写成「有留言 **或** 有公告」，而后端那时
既不下发 `notice`、零留言活动的 `list` 也为空 —— 两个条件同时为假，
整块留言板（含「我要留言」入口与空态）一起不渲染，用户永远发不出第一条留言。
本脚本按契约 §5.8 逐字段断言，任一条回退都会 FAIL。

## 用法（在 manzhan-ticket 根目录）
    python scripts/smoke_message_board.py
    python scripts/smoke_message_board.py --base https://127.0.0.1:8080
    python scripts/smoke_message_board.py --finished-event-id 9001000000000000016
    python scripts/smoke_message_board.py --token <C端JWT>     # 加测登录态 canPublish

## 前置
    · api-c 已启动（默认探测 8080，http/https 自动识别）
    · 库里至少有「一条 VISIBLE 留言的活动」与「零留言的活动」各一个
      （V1 演示种子满足：夏日漫展 4 条 / 冬日漫展 0 条）

## 为什么登录态要传 --token
C 端登录走 `wx.login`，没有账密可自动化（与 admin 那套不同）。
拿不到 token 时脚本**明确打印 SKIP**，不伪装成通过。
token 从微信开发者工具 → Network → 任意请求的 Authorization 头里复制。

## 为什么不用 DB
活动与留言状态全部从 C 端公开接口读，脚本零直连数据库，
换环境（远程 / 演示库）也能直接跑。
"""

import argparse
import http.client
import json
import ssl
import sys

RESULTS = []

# 契约 §5.8「list[] 元素」全字段（顺序无关）
LIST_FIELDS = ("messageId", "userId", "nickname", "avatarUrl", "content", "images",
               "isTop", "replyContent", "replyTime", "createdAt")

# 板级字段（本次修复的核心：这两个不及时，前端门条件无门可进）
BOARD_FIELDS = ("notice", "canPublish", "list", "total", "pageNum", "pageSize", "hasNext")


# ============================== 基础设施 ==============================

def _ssl_context():
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    return ctx


class Api:
    """极简 HTTP 客户端（stdlib），http / https 自适应。"""

    def __init__(self, base):
        self.base = base.rstrip("/")
        self.scheme = "https" if self.base.startswith("https") else "http"
        host = self.base.split("://", 1)[1]
        self.host = host.split("/", 1)[0].split(":")[0]
        self.port = int(host.split(":", 1)[1]) if ":" in host else (
            443 if self.scheme == "https" else 80)

    def call(self, method, path, token=None, body=None, headers=None, timeout=20):
        conn_cls = (http.client.HTTPSConnection if self.scheme == "https"
                    else http.client.HTTPConnection)
        kwargs = {"timeout": timeout}
        if self.scheme == "https":
            kwargs["context"] = _ssl_context()
        conn = conn_cls(self.host, self.port, **kwargs)
        all_headers = {"Accept": "application/json"}
        if token:
            all_headers["Authorization"] = "Bearer " + token
        if headers:
            all_headers.update(headers)
        raw = None
        if body is not None:
            raw = json.dumps(body, ensure_ascii=False).encode("utf-8")
            all_headers["Content-Type"] = "application/json; charset=utf-8"
        try:
            conn.request(method, path, body=raw, headers=all_headers)
            resp = conn.getresponse()
            text = resp.read().decode("utf-8", "replace")
            status = resp.status
        finally:
            conn.close()
        try:
            payload = json.loads(text) if text else None
        except json.JSONDecodeError:
            payload = None
        return status, payload


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))
    line = "[%s] %s" % ("PASS" if ok else "FAIL", name)
    if detail:
        line += "  → " + detail
    print(line)
    return ok


def skip(name, why):
    RESULTS.append((name, True, "SKIP: " + why))
    print("[SKIP] %s  → %s" % (name, why))


def section(title):
    print("\n" + "=" * 78)
    print(title)
    print("=" * 78)


def fail_and_exit(message):
    print("\n[ABORT] " + message)
    print("\n汇总：%d 项，失败 %d 项"
          % (len(RESULTS), sum(1 for _, ok, d in RESULTS if not ok and not d.startswith("SKIP"))))
    sys.exit(2)


# ============================== 探测 ==============================

def probe_base(explicit):
    """显式给了就用；否则依次试 https / http 的 8080。"""
    if explicit:
        return explicit
    for candidate in ("https://127.0.0.1:8080", "http://127.0.0.1:8080"):
        api = Api(candidate)
        try:
            status, _ = api.call("GET", "/actuator/health", timeout=5)
            if status == 200:
                return candidate
        except Exception:  # noqa: BLE001 —— 探测阶段任何异常都只代表「这个候选不通」
            continue
    fail_and_exit("探测不到 api-c（试过 https/http 的 127.0.0.1:8080）。请先启动它，或用 --base 指定。")


def discover_events(api):
    """从 C 端活动列表里挑出「有可见留言」与「零留言」两类活动。"""
    status, payload = api.call("GET", "/api/events?pageNum=1&pageSize=50")
    if status != 200 or (payload or {}).get("code") != 0:
        fail_and_exit("拉活动列表失败：http=%s body=%s" % (status, payload))
    events = ((payload.get("data") or {}).get("list") or [])
    if not events:
        fail_and_exit("活动列表为空，先铺演示数据（scripts/seed_user_demo.py）")

    with_messages, without_messages = None, None
    for ev in events:
        eid = ev.get("eventId")
        if not eid:
            continue
        st, pl = api.call("GET", "/api/events/%s/messages?pageNum=1&pageSize=1" % eid)
        if st != 200 or (pl or {}).get("code") != 0:
            continue
        total = ((pl.get("data") or {}).get("total") or 0)
        if total > 0 and with_messages is None:
            with_messages = ev
        elif total == 0 and without_messages is None:
            without_messages = ev
        if with_messages and without_messages:
            break
    return events, with_messages, without_messages


# ============================== 断言 ==============================

def assert_board_shape(prefix, data):
    """板级字段齐备 + 类型正确（本次修复的核心）。"""
    missing = [k for k in BOARD_FIELDS if k not in data]
    check("%s · 板级字段齐备 %s" % (prefix, "/".join(BOARD_FIELDS)),
          not missing, "缺：%s" % (missing or "无"))
    check("%s · notice 是非空字符串（BR-MSG-005 公告条）" % prefix,
          isinstance(data.get("notice"), str) and data.get("notice").strip() != "",
          "notice=%r" % (data.get("notice"),))
    check("%s · canPublish 是布尔" % prefix,
          isinstance(data.get("canPublish"), bool),
          "type=%s value=%r" % (type(data.get("canPublish")).__name__, data.get("canPublish")))
    check("%s · 分页字段是数值" % prefix,
          all(isinstance(data.get(k), (int, float)) for k in ("total", "pageNum", "pageSize")),
          "total=%r pageNum=%r pageSize=%r"
          % (data.get("total"), data.get("pageNum"), data.get("pageSize")))
    check("%s · hasNext 是布尔" % prefix,
          isinstance(data.get("hasNext"), bool), "hasNext=%r" % (data.get("hasNext"),))


def assert_item_shape(prefix, item):
    """list[] 元素逐字段对齐契约 §5.8。"""
    missing = [k for k in LIST_FIELDS if k not in item]
    check("%s · list[] 元素字段齐备（createdAt / isTop / avatarUrl）" % prefix,
          not missing, "缺：%s" % (missing or "无"))
    check("%s · 不再出现旧字段名 publishTime" % prefix,
          "publishTime" not in item, "keys=%s" % ",".join(sorted(item)))
    check("%s · isTop 是布尔" % prefix,
          isinstance(item.get("isTop"), bool), "isTop=%r" % (item.get("isTop"),))
    check("%s · createdAt 可解析（非空串）" % prefix,
          isinstance(item.get("createdAt"), str) and item.get("createdAt", "").strip() != "",
          "createdAt=%r" % (item.get("createdAt"),))
    check("%s · images 是数组" % prefix,
          isinstance(item.get("images"), list), "images=%r" % (item.get("images"),))


def main():
    parser = argparse.ArgumentParser(description="留言板 API-C-031 冒烟（契约 §5.8）")
    parser.add_argument("--base", default=None,
                        help="服务地址，缺省自动探测 https://127.0.0.1:8080 与 http://127.0.0.1:8080")
    parser.add_argument("--event-id", default=None,
                        help="指定「有留言」的活动；缺省自动发现")
    parser.add_argument("--empty-event-id", default=None,
                        help="指定「零留言」的活动；缺省自动发现")
    parser.add_argument("--finished-event-id", default=None,
                        help="已结束活动（BR-MSG-009 只读态），给了才测这一组")
    parser.add_argument("--token", default=None,
                        help="C 端 access token（微信开发者工具复制）；给了才测登录态 canPublish")
    args = parser.parse_args()

    api = Api(probe_base(args.base))
    print("目标：%s" % api.base)

    # ---------- 0. 选活动 ----------
    section("0. 选活动")
    events, with_msg, no_msg = discover_events(api)
    if args.event_id:
        with_msg = {"eventId": args.event_id, "title": "（--event-id 指定）"}
    if args.empty_event_id:
        no_msg = {"eventId": args.empty_event_id, "title": "（--empty-event-id 指定）"}
    if not with_msg:
        fail_and_exit("找不到「有可见留言」的活动。先给某个活动发一条 VISIBLE 留言，或用 --event-id 指定。")
    if not no_msg:
        fail_and_exit("找不到「零留言」的活动 —— 而这恰恰是本脚本最想验的场景。请用 --empty-event-id 指定。")
    check("0 · 找到有留言的活动", True,
          "%s %s" % (with_msg.get("eventId"), with_msg.get("title")))
    check("0 · 找到零留言的活动", True,
          "%s %s" % (no_msg.get("eventId"), no_msg.get("title")))

    # ---------- 1. 有留言的活动：板级 + 元素字段 ----------
    section("1. 有留言的活动（游客）：notice / canPublish / list[] 字段")
    status, payload = api.call(
        "GET", "/api/events/%s/messages?pageNum=1&pageSize=5" % with_msg["eventId"])
    ok = status == 200 and (payload or {}).get("code") == 0
    check("1 · 免登录可访问（GET 白名单）", ok,
          "http=%s code=%s" % (status, (payload or {}).get("code")))
    if not ok:
        fail_and_exit("列表接口不可用，后续断言无意义")
    data = payload.get("data") or {}
    assert_board_shape("1", data)
    check("1 · 游客 canPublish 恒为 false（契约：登录 + 未结束）",
          data.get("canPublish") is False, "canPublish=%r" % (data.get("canPublish"),))
    items = data.get("list") or []
    check("1 · list 非空", len(items) > 0, "len=%d" % len(items))
    if items:
        assert_item_shape("1", items[0])
        # 排序：置顶优先。若有置顶项，首条必须是置顶项（后端 orderByDesc(is_top)）
        any_top = any(i.get("isTop") is True for i in items)
        if any_top:
            check("1 · 置顶优先（is_top DESC）", items[0].get("isTop") is True,
                  "首条 isTop=%r" % (items[0].get("isTop"),))
        else:
            skip("1 · 置顶优先（is_top DESC）", "本页无置顶留言")

    # ---------- 2. 零留言的活动：这才是被吞掉的那一类 ----------
    section("2. 零留言的活动（游客）：区块必须有门可进")
    status, payload = api.call(
        "GET", "/api/events/%s/messages" % no_msg["eventId"])
    ok = status == 200 and (payload or {}).get("code") == 0
    check("2 · 接口正常返回", ok, "http=%s code=%s" % (status, (payload or {}).get("code")))
    if ok:
        data_empty = payload.get("data") or {}
        assert_board_shape("2", data_empty)
        check("2 · list 为空数组", data_empty.get("list") == [],
              "list=%r" % (data_empty.get("list"),))
        check("2 · total = 0", data_empty.get("total") == 0,
              "total=%r" % (data_empty.get("total"),))
        check("2 · hasNext = false", data_empty.get("hasNext") is False,
              "hasNext=%r" % (data_empty.get("hasNext"),))
        # ★ 本次修复的判定点：空板也要有 notice，前端才有门可进
        check("2 · 空留言板仍下发 notice（前端门条件不再被吞）",
              isinstance(data_empty.get("notice"), str)
              and data_empty.get("notice", "").strip() != "",
              "notice=%r" % (data_empty.get("notice"),))
        check("2 · 空留言板 canPublish 仍是布尔（游客 false）",
              data_empty.get("canPublish") is False,
              "canPublish=%r" % (data_empty.get("canPublish"),))

    # ---------- 3. 分页语义 ----------
    section("3. 分页语义")
    st, pl = api.call("GET", "/api/events/%s/messages?pageNum=1&pageSize=1" % with_msg["eventId"])
    d = (pl or {}).get("data") or {}
    if (d.get("total") or 0) > 1:
        check("3 · pageSize=1 且 total>1 → hasNext=true", d.get("hasNext") is True,
              "total=%s hasNext=%r" % (d.get("total"), d.get("hasNext")))
        check("3 · pageSize 生效（只返回 1 条）", len(d.get("list") or []) == 1,
              "len=%d" % len(d.get("list") or []))
    else:
        skip("3 · pageSize 生效", "该活动留言不足 2 条")

    # ---------- 4. 已结束活动（BR-MSG-009 只读态） ----------
    section("4. 已结束活动：可读不可发")
    if args.finished_event_id:
        st, pl = api.call("GET", "/api/events/%s" % args.finished_event_id)
        d = (pl or {}).get("data") or {}
        check("4 · 活动状态确为 FINISHED", d.get("status") == "FINISHED",
              "status=%r" % (d.get("status"),))
        st, pl = api.call("GET", "/api/events/%s/messages" % args.finished_event_id)
        dm = (pl or {}).get("data") or {}
        check("4 · 留言列表仍可读（可读不可发）",
              st == 200 and (pl or {}).get("code") == 0,
              "http=%s code=%s" % (st, (pl or {}).get("code")))
        check("4 · canPublish=false（boardOpen 生效）", dm.get("canPublish") is False,
              "canPublish=%r" % (dm.get("canPublish"),))
    else:
        skip("4 · 已结束活动只读态", "未传 --finished-event-id")

    # ---------- 5. 登录态（需要人工提供 token） ----------
    section("5. 登录态：canPublish 应为 true（未结束活动）")
    if args.token:
        st, pl = api.call("GET", "/api/events/%s/messages" % with_msg["eventId"],
                          token=args.token)
        d = (pl or {}).get("data") or {}
        check("5 · 带合法 token 仍是 http 200", st == 200,
              "http=%s code=%s" % (st, (pl or {}).get("code")))
        check("5 · 登录 + 活动未结束 → canPublish=true", d.get("canPublish") is True,
              "canPublish=%r status=%r"
              % (d.get("canPublish"), with_msg.get("status")))
        if args.finished_event_id:
            st, pl = api.call("GET", "/api/events/%s/messages" % args.finished_event_id,
                              token=args.token)
            d = (pl or {}).get("data") or {}
            check("5 · 登录 + 活动已结束 → canPublish 仍 false", d.get("canPublish") is False,
                  "canPublish=%r" % (d.get("canPublish"),))
    else:
        skip("5 · 登录态 canPublish=true", "未传 --token（C 端无账密登录，需人工从开发者工具复制）")

    # ---------- 6. 已知缺口（仅提示，不计失败） ----------
    section("6. 已知缺口提示（不计入通过率）")
    st, pl = api.call("GET", "/api/events/1/messages")
    d = (pl or {}).get("data") or {}
    print("[INFO] 不存在的活动 id：http=%s code=%s total=%r —— 契约 §5.8 写的是 41005，"
          "当前实现返回空页（本次未改，属独立缺口）"
          % (st, (pl or {}).get("code"), d.get("total")))

    # ---------- 汇总 ----------
    section("汇总")
    failed = [r for r in RESULTS if not r[1] and not r[2].startswith("SKIP")]
    skipped = [r for r in RESULTS if r[2].startswith("SKIP")]
    for name, ok, detail in failed:
        print("[FAIL] %s  → %s" % (name, detail))
    print("\n共 %d 项，通过 %d 项，跳过 %d 项，失败 %d 项"
          % (len(RESULTS), len(RESULTS) - len(skipped) - len(failed),
             len(skipped), len(failed)))
    sys.exit(0 if not failed else 1)


if __name__ == "__main__":
    main()
