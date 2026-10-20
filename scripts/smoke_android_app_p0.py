#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
安卓值班台 P0 · 冒烟脚本（B5）

覆盖 docs/START-P0-ANDROID-APP.md §2 B5 的 9 项验收，逐项打印 PASS/FAIL 与证据。
可重复执行：账号口令由脚本自己重置成固定值（幂等），不依赖任何「上一次的状态」。

用法（在 manzhan-ticket 根目录）：
    python scripts/smoke_android_app_p0.py
    python scripts/smoke_android_app_p0.py --base http://127.0.0.1:8081
    python scripts/smoke_android_app_p0.py --no-reset   # 不改口令，直接用手上的口令登录

前置：
    · api-admin 已启动（默认探测 8081，http/https 自动识别）
    · Redis 可读（验证码明文在 admin:captcha:{uuid}，脚本用 redis-cli 取）
    · 账号：admin / operator / verifier 三个账号存在（V1 种子 + 演示种子）

为什么用 Python 而不是 .sh：本机 curl 打 127.0.0.1 偶发 http=000（FlClash TUN 劫持
loopback），且要解 JWT payload、取验证码明文、做 JSON 断言 —— 用 stdlib 一次做完，
失败时能打印「哪条断言、实际值是什么」，比一串 curl + jq 可靠。
"""

import argparse
import base64
import http.client
import json
import shutil
import ssl
import subprocess
import sys
import time

# 三个账号的口令：admin 是既有本地口令；operator / verifier 由脚本重置成固定值
ADMIN_USER = "admin"
ADMIN_PWD_DEFAULT = "Manzhan@2027"
SMOKE_PWD = "Smoke@2026"

# 目标账号（角色 1002 / 1005）
OPERATOR_USER = "operator"
VERIFIER_USER = "verifier"

RESULTS = []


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
        """返回 (http_status, payload_dict_or_None)。"""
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


def find_redis_cli(explicit):
    if explicit:
        return explicit
    candidate = shutil.which("redis-cli")
    if candidate:
        return candidate
    for path in ("C:/Program Files/Redis/redis-cli.exe",
                 "C:/Program Files/Memurai/redis-cli.exe",
                 "C:/redis/redis-cli.exe"):
        try:
            import os
            if os.path.exists(path):
                return path
        except OSError:
            continue
    return None


def redis_get(cli, key):
    out = subprocess.run([cli, "GET", key], capture_output=True, text=True, timeout=10)
    value = (out.stdout or "").strip()
    return value or None


def jwt_payload(token):
    """解 JWT payload（只解不验，用于断言服务端下发的 perms）。"""
    parts = token.split(".")
    if len(parts) < 2:
        return {}
    segment = parts[1]
    segment += "=" * (-len(segment) % 4)
    return json.loads(base64.urlsafe_b64decode(segment.encode("ascii")).decode("utf-8"))


# ============================== 断言与输出 ==============================

def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))
    flag = "PASS" if ok else "FAIL"
    line = "[%s] %s" % (flag, name)
    if detail:
        line += "  → " + detail
    print(line)
    return ok


def section(title):
    print("\n" + "=" * 78)
    print(title)
    print("=" * 78)


def fail_and_exit(message):
    print("\n[ABORT] " + message)
    print("\n汇总：%d 项，失败 %d 项" % (len(RESULTS), sum(1 for _, ok, _ in RESULTS if not ok)))
    sys.exit(2)


# ============================== 业务步骤 ==============================

def login(api, redis_cli, username, password, device_id=None, device_name=None,
          version_code=None):
    """登录并返回 (token, refresh_token, payload)。验证码明文从 Redis 取。"""
    status, payload = api.call("GET", "/api/admin/auth/captcha")
    if status != 200 or not payload or payload.get("code") != 0:
        fail_and_exit("取验证码失败：http=%s body=%s" % (status, payload))
    uuid = payload["data"]["uuid"]
    code = redis_get(redis_cli, "admin:captcha:" + uuid)
    if not code:
        fail_and_exit("Redis 里取不到验证码明文 admin:captcha:%s" % uuid)

    headers = {}
    if device_id:
        headers["X-Device-Id"] = device_id
    if device_name:
        headers["X-Device-Name"] = device_name
    if version_code is not None:
        headers["X-App-Version-Code"] = str(version_code)

    status, payload = api.call("POST", "/api/admin/auth/login", body={
        "username": username, "password": password,
        "captchaUuid": uuid, "captchaCode": code,
    }, headers=headers)
    if status != 200 or not payload or payload.get("code") != 0:
        fail_and_exit("登录失败 user=%s http=%s body=%s" % (username, status, payload))
    data = payload["data"]
    return data["token"], data["refreshToken"], jwt_payload(data["token"])


def ensure_password(api, admin_token, username, new_password):
    """把演示账号的口令重置成固定值（幂等），避免依赖「上次谁改过密码」。"""
    status, payload = api.call("GET", "/api/admin/system/admins?keyword=%s&pageSize=50" % username,
                               token=admin_token)
    if status != 200 or not payload or payload.get("code") != 0:
        fail_and_exit("查账号失败 keyword=%s http=%s body=%s" % (username, status, payload))
    # PageResult 的形状是 {list, total, pageNum, pageSize}
    rows = (payload.get("data") or {}).get("list") or []
    target = None
    for row in rows:
        if row.get("username") == username:
            target = row
            break
    if not target:
        fail_and_exit("找不到账号 %s（V1 种子 + 演示种子应存在）" % username)
    admin_id = target["id"]
    status, payload = api.call("PUT", "/api/admin/system/admins/%s/password" % admin_id,
                               token=admin_token,
                               body={"newPassword": new_password, "needChangePwd": False})
    if status != 200 or not payload or payload.get("code") != 0:
        fail_and_exit("重置口令失败 user=%s http=%s body=%s" % (username, status, payload))
    return admin_id


def step_perms(label, perms, must_have, must_not_have):
    have = [p for p in must_have if p in perms]
    check("%s · JWT perms 含 %s" % (label, "/".join(must_have)),
          len(have) == len(must_have),
          "缺 %s（共 %d 项）" % ([p for p in must_have if p not in perms], len(perms))
          if len(have) != len(must_have) else "共 %d 项" % len(perms))
    if must_not_have:
        leaked = [p for p in must_not_have if p in perms]
        check("%s · JWT perms 不含 %s" % (label, "/".join(must_not_have)),
              not leaked, "意外包含 %s" % leaked if leaked else "已收回")


def pick_event_with_sessions(api, admin_token):
    """挑一个「场次数最多」的在售活动：workbench 不带 eventId 时只统计【今天】的场次，
    而演示数据的场次都不在当天 —— 不传 eventId 会得到一个空数组，断言就退化成
    「空数组里当然没有 ticketCount」这种假通过。"""
    status, payload = api.call("GET", "/api/admin/event/list?pageSize=50&status=ON_SALE",
                               token=admin_token)
    if status != 200 or not payload or payload.get("code") != 0:
        fail_and_exit("取活动列表失败 http=%s body=%s" % (status, payload))
    rows = (payload.get("data") or {}).get("list") or []
    best = None
    for row in rows:
        count = int(row.get("sessionCount") or 0)
        if count > 0 and (best is None or count > best[1]):
            best = (row.get("id"), count)
    if not best:
        fail_and_exit("没有「带场次」的在售活动，无法验证 workbench 两套返回")
    return best[0], best[1]


def step_workbench(api, token, label, expect_public, expect_personal, event_id):
    path = "/api/admin/verify/workbench?eventId=%s" % event_id
    status, payload = api.call("GET", path, token=token)
    if status != 200 or not payload or payload.get("code") != 0:
        check("%s · GET /verify/workbench?eventId 可用" % label, False,
              "http=%s body=%s" % (status, payload))
        return
    data = payload["data"]
    today = data.get("today") or {}
    sessions = data.get("sessions") or []
    row_keys = set(sessions[0].keys()) if sessions else set()
    check("%s · 该活动有场次可供核对（否则断言无意义）" % label, len(sessions) > 0,
          "场次数=%d" % len(sessions))

    if expect_public:
        check("%s · today 含全馆 verifiedCount + 每场 ticketCount/capacity" % label,
              "verifiedCount" in today and "ticketCount" in row_keys and "capacity" in row_keys,
              "today keys=%s / session keys=%s" % (sorted(today), sorted(row_keys)))
        check("%s · 完整口径同时保留我的计数" % label,
              "myVerifiedCount" in today, "today keys=%s" % sorted(today))

    if expect_personal:
        forbidden_today = [k for k in ("verifiedCount", "verifiedTicketCount",
                                       "revokedCount", "manualCount") if k in today]
        forbidden_row = [k for k in ("ticketCount", "capacity", "verifiedTicketCount",
                                     "verifiedEntryCount", "progress") if k in row_keys]
        check("%s · today 只有个人计数（无全馆 verifiedCount/verifiedTicketCount）" % label,
              not forbidden_today, "意外出现 %s" % forbidden_today if forbidden_today
              else "today keys=%s" % sorted(today))
        check("%s · sessions 无 ticketCount/capacity/verifiedTicketCount/"
              "verifiedEntryCount/progress" % label,
              not forbidden_row, "意外出现 %s" % forbidden_row if forbidden_row
              else ("session keys=%s" % sorted(row_keys) if row_keys else "今日无场次（空数组）"))
        check("%s · today 含 myVerifiedCount / myRevokedCount / myManualCount / myHourly" % label,
              all(k in today for k in ("myVerifiedCount", "myRevokedCount",
                                       "myManualCount", "myHourly")),
              "myHourly=%s" % json.dumps(today.get("myHourly"), ensure_ascii=False))


def step_dashboard_mobile(api, token, label, expect=None):
    status, payload = api.call("GET", "/api/admin/dashboard/mobile?range=1", token=token)
    if status != 200 or not payload or payload.get("code") != 0:
        check("%s · GET /dashboard/mobile 可用" % label, False,
              "http=%s body=%s" % (status, payload))
        return
    data = payload["data"]
    modules = data.get("modules") or {}
    todo = data.get("todo")
    print("    modules = %s" % json.dumps(modules, ensure_ascii=False))
    print("    todo    = %s" % json.dumps(todo, ensure_ascii=False))
    print("    sessions.summary = %s" % json.dumps(
        (data.get("sessions") or {}).get("summary"), ensure_ascii=False))
    check("%s · modules 四块状态齐备" % label,
          set(modules) == {"overview", "patrol", "sessions", "todo"},
          json.dumps(modules, ensure_ascii=False))
    for key, expected in (expect or {}).items():
        actual = None if todo is None else todo.get(key)
        is_null = actual is None
        ok = (expected == "null" and is_null) or (expected == "number" and isinstance(actual, int))
        check("%s · todo.%s 期望 %s" % (label, key, expected), ok, "实际 %r" % (actual,))


def main():
    parser = argparse.ArgumentParser(description="安卓值班台 P0 冒烟（B5）")
    parser.add_argument("--base", default=None,
                        help="服务地址，缺省自动探测 https://127.0.0.1:8081 与 http://127.0.0.1:8081")
    parser.add_argument("--admin-pwd", default=ADMIN_PWD_DEFAULT)
    parser.add_argument("--smoke-pwd", default=SMOKE_PWD)
    parser.add_argument("--no-reset", action="store_true",
                        help="不重置 operator/verifier 口令（用 --ops-pwd / --ver-pwd 提供）")
    parser.add_argument("--ops-pwd", default=None)
    parser.add_argument("--ver-pwd", default=None)
    parser.add_argument("--redis-cli", default=None)
    args = parser.parse_args()

    redis_cli = find_redis_cli(args.redis_cli)
    if not redis_cli:
        fail_and_exit("找不到 redis-cli（验证码明文在 Redis，必须能读）；用 --redis-cli 指定路径")

    # ---------- 探测协议 ----------
    if args.base:
        api = Api(args.base)
    else:
        api = None
        for candidate in ("https://127.0.0.1:8081", "http://127.0.0.1:8081"):
            probe = Api(candidate)
            try:
                status, payload = probe.call("GET", "/api/admin/app/version", timeout=5)
            except Exception:
                continue
            if status == 200 and payload and payload.get("code") == 0:
                api = probe
                break
        if api is None:
            fail_and_exit("探测不到 api-admin（8081 http/https 均失败）—— 先启动 api-admin")
    print("目标服务：%s（redis-cli=%s）" % (api.base, redis_cli))

    # ---------- 0. 准备账号 ----------
    section("0. 准备账号（admin 登录 + 重置演示账号口令）")
    admin_token, _, admin_claims = login(api, redis_cli, ADMIN_USER, args.admin_pwd,
                                         device_id="smoke-dev-admin",
                                         device_name="Smoke Runner (PC)")
    check("admin 登录成功", True, "super=%s" % admin_claims.get("super", admin_claims.get("isSuper")))
    if not args.no_reset:
        ops_pwd = ver_pwd = args.smoke_pwd
        ensure_password(api, admin_token, OPERATOR_USER, ops_pwd)
        ensure_password(api, admin_token, VERIFIER_USER, ver_pwd)
        print("    已把 %s / %s 的口令重置为 %s（needChangePwd=false）"
              % (OPERATOR_USER, VERIFIER_USER, args.smoke_pwd))
    else:
        ops_pwd = args.ops_pwd
        ver_pwd = args.ver_pwd
        if not ops_pwd or not ver_pwd:
            fail_and_exit("--no-reset 必须同时给 --ops-pwd 与 --ver-pwd")

    ver_token, ver_refresh, ver_claims = login(
        api, redis_cli, VERIFIER_USER, ver_pwd,
        device_id="smoke-dev-ver-A", device_name="Xiaomi 14 · Android 15", version_code=1)
    ops_token, ops_refresh, ops_claims = login(
        api, redis_cli, OPERATOR_USER, ops_pwd,
        device_id="smoke-dev-ops-A", device_name="Pixel 8 · Android 14", version_code=1)

    # ---------- 1 / 2. V5 迁移效果（**看 JWT，不看库表**） ----------
    section("1+2. V5 迁移效果：verifier 收回 signup:checkin / operator 补授申证三权限")
    ver_perms = ver_claims.get("perms") or []
    ops_perms = ops_claims.get("perms") or []
    step_perms("1 verifier", ver_perms,
               must_have=["adm:verify:scan", "adm:verify:view",
                          "adm:pass:scan", "adm:verify:revoke:apply"],
               must_not_have=["adm:signup:checkin"])
    step_perms("2 operator", ops_perms,
               must_have=["adm:pass:apply:list", "adm:pass:apply:detail", "adm:pass:audit"],
               must_not_have=[])

    # ---------- 3 / 4. workbench 两套返回 ----------
    section("3+4. GET /verify/workbench：同一端点两套返回")
    event_id, session_count = pick_event_with_sessions(api, admin_token)
    print("    校验用活动 eventId=%s（场次 %d 个）" % (event_id, session_count))
    step_workbench(api, ver_token, "3 verifier", expect_public=False, expect_personal=True,
                   event_id=event_id)
    step_workbench(api, ops_token, "4 operator", expect_public=True, expect_personal=False,
                   event_id=event_id)

    # ---------- 5 / 6. 越权直调 ----------
    section("5+6. 越权直调（前端拦不住，后端必须 40021）")
    status, payload = api.call("POST", "/api/admin/signup/records/1/checkin",
                               token=ver_token, body={"remark": "smoke"})
    check("5 verifier → POST /signup/records/1/checkin 返回 40021",
          status == 403 and payload and payload.get("code") == 40021,
          "http=%s code=%s msg=%s" % (status, (payload or {}).get("code"),
                                      (payload or {}).get("message")))

    status, payload = api.call("POST", "/api/admin/refund/1/final-review",
                               token=ops_token, body={"approved": True, "opinion": "smoke"})
    check("6 operator → POST /refund/1/final-review 返回 40021",
          status == 403 and payload and payload.get("code") == 40021,
          "http=%s code=%s msg=%s" % (status, (payload or {}).get("code"),
                                      (payload or {}).get("message")))

    # ---------- 7. dashboard/mobile 三角色 ----------
    section("7. GET /dashboard/mobile：逐块按权限裁剪（null = 无权，0 = 真的没有）")
    step_dashboard_mobile(api, admin_token, "7 super", expect={
        "refundFirstReviewCount": "number",
        "refundFinalReviewCount": "number",
        "signupPendingCount": "number",
        "messagePendingCount": "number",
        "passApplyPendingCount": "number",
        "revokeApplyPendingCount": "number",
    })
    step_dashboard_mobile(api, ops_token, "7 operator", expect={
        "refundFirstReviewCount": "number",
        "refundFinalReviewCount": "null",
        "signupPendingCount": "number",
        "messagePendingCount": "number",
        "passApplyPendingCount": "number",
        "revokeApplyPendingCount": "number",
    })
    step_dashboard_mobile(api, ver_token, "7 verifier", expect={
        "refundFirstReviewCount": "null",
        "refundFinalReviewCount": "null",
        "signupPendingCount": "null",
        "messagePendingCount": "null",
        "passApplyPendingCount": "null",
        "revokeApplyPendingCount": "null",
    })

    # ---------- 8. 设备会话 ----------
    section("8. GET/DELETE /auth/sessions：当前标记 + 远程下线")
    # 第二台设备（不同 X-Device-Id），用于被踢
    ver_b_token, _, ver_b_claims = login(
        api, redis_cli, VERIFIER_USER, ver_pwd,
        device_id="smoke-dev-ver-B", device_name="Redmi K70 · Android 15", version_code=1)

    status, payload = api.call("GET", "/api/admin/auth/sessions", token=ver_token)
    ok = status == 200 and payload and payload.get("code") == 0
    sessions = (payload or {}).get("data", {}).get("list") or []
    total = (payload or {}).get("data", {}).get("total")
    current = [s for s in sessions if s.get("current")]
    check("8 · GET /auth/sessions 可用且 total == list 长度",
          ok and total == len(sessions),
          "total=%s len=%s" % (total, len(sessions)))
    print("    sessions = %s" % json.dumps(sessions, ensure_ascii=False, indent=None))
    check("8 · 恰好一个 current 标记（且是 A 设备）",
          len(current) == 1 and current[0].get("deviceId") == "smoke-dev-ver-A",
          "current=%s" % json.dumps(current, ensure_ascii=False))
    check("8 · 设备名/登录时间/最近活跃已落 meta",
          all(current[0].get(k) for k in ("deviceName", "loginAt", "lastSeenAt", "ip")),
          json.dumps(current[0], ensure_ascii=False) if current else "无 current 行")

    target = [s for s in sessions if s.get("deviceId") == "smoke-dev-ver-B"]
    if not target:
        check("8 · 找到 B 设备会话", False, "sessions 里没有 smoke-dev-ver-B")
    else:
        sid_b = target[0]["sid"]
        status, payload = api.call("DELETE", "/api/admin/auth/sessions/%s" % sid_b,
                                   token=ver_token)
        check("8 · A 踢掉 B → 200 且 revoked=true",
              status == 200 and (payload or {}).get("code") == 0
              and (payload or {}).get("data", {}).get("revoked") is True,
              "http=%s body=%s" % (status, payload))

        status, payload = api.call("GET", "/api/admin/auth/profile", token=ver_b_token)
        # 40015 的 HTTP 状态按错误码定义是 400（AdminErrorCode.SESSION_INVALID），
        # 不是 401 —— 401 只给「未携带 / 令牌非法」
        check("8 · 被踢的 B 下次请求收到 40015",
              (payload or {}).get("code") == 40015,
              "http=%s code=%s" % (status, (payload or {}).get("code")))

        status, payload = api.call("GET", "/api/admin/auth/profile", token=ver_token)
        check("8 · A 自己不受影响（仍 200）",
              status == 200 and (payload or {}).get("code") == 0,
              "http=%s" % status)

    # 当前会话不允许从这里下线
    status, payload = api.call("GET", "/api/admin/auth/sessions", token=ver_token)
    mine = [s for s in ((payload or {}).get("data", {}).get("list") or []) if s.get("current")]
    if mine:
        status, payload = api.call("DELETE", "/api/admin/auth/sessions/%s" % mine[0]["sid"],
                                   token=ver_token)
        check("8 · 踢自己被拒（提示走退出登录）",
              status == 400 and (payload or {}).get("code") == 40002,
              "http=%s code=%s msg=%s" % (status, (payload or {}).get("code"),
                                          (payload or {}).get("message")))

    # ---------- 8b. refresh 轮换时 meta 迁移 ----------
    # refresh 每次都换新 sid；若 meta 不迁移，设备列表会在一次静默续期后清空 ——
    # 这个 bug 只在「续期过一次」之后才出现，所以必须单独验一次。
    section("8b. POST /auth/refresh：sid 轮换后设备元数据必须跟着搬走")
    c_token, c_refresh, _ = login(
        api, redis_cli, VERIFIER_USER, ver_pwd,
        device_id="smoke-dev-ver-C", device_name="vivo X100 · Android 15", version_code=1)
    status, payload = api.call("POST", "/api/admin/auth/refresh",
                               body={"refreshToken": c_refresh})
    ok = status == 200 and (payload or {}).get("code") == 0
    new_token = ((payload or {}).get("data") or {}).get("token")
    check("8b · 刷新成功并换发新 token", ok and bool(new_token),
          "http=%s code=%s" % (status, (payload or {}).get("code")))
    if new_token:
        status, payload = api.call("GET", "/api/admin/auth/sessions", token=new_token)
        rows = [r for r in ((payload or {}).get("data", {}).get("list") or [])
                if r.get("deviceId") == "smoke-dev-ver-C"]
        check("8b · 轮换后设备仍只有一条（旧 sid 已删）", len(rows) == 1,
              "命中 %d 条" % len(rows))
        if rows:
            check("8b · deviceName / loginAt 已迁移到新 sid",
                  rows[0].get("deviceName") == "vivo X100 · Android 15"
                  and bool(rows[0].get("loginAt")),
                  json.dumps(rows[0], ensure_ascii=False))
        status, payload = api.call("GET", "/api/admin/auth/profile", token=c_token)
        check("8b · 旧 access token 已失效（40015）",
              (payload or {}).get("code") == 40015,
              "http=%s code=%s" % (status, (payload or {}).get("code")))

    # ---------- 9. 版本检查 ----------
    section("9. GET /app/version：未登录可访问（强制升级必须先于登录）")
    status, payload = api.call("GET", "/api/admin/app/version?platform=ANDROID")
    data = (payload or {}).get("data") or {}
    check("9 · 未带 token 也返回 200",
          status == 200 and (payload or {}).get("code") == 0,
          "http=%s code=%s" % (status, (payload or {}).get("code")))
    check("9 · 契约字段齐备",
          all(k in data for k in ("latestVersionCode", "latestVersionName",
                                  "minSupportedVersionCode", "downloadUrl",
                                  "releaseNotes", "forceUpdate")),
          json.dumps(data, ensure_ascii=False))
    check("9 · 未上报 versionCode 时不误判强制升级",
          data.get("forceUpdate") is False, "forceUpdate=%s" % data.get("forceUpdate"))
    status, payload = api.call(
        "GET", "/api/admin/app/version?platform=ANDROID&versionCode=0")
    data_low = (payload or {}).get("data") or {}
    check("9 · versionCode=0 < minSupported → forceUpdate=true",
          data_low.get("forceUpdate") is True,
          "min=%s forceUpdate=%s" % (data_low.get("minSupportedVersionCode"),
                                     data_low.get("forceUpdate")))

    # ---------- 汇总 ----------
    section("汇总")
    failed = [r for r in RESULTS if not r[1]]
    for name, ok, detail in RESULTS:
        if not ok:
            print("[FAIL] %s  → %s" % (name, detail))
    print("\n共 %d 项，通过 %d 项，失败 %d 项"
          % (len(RESULTS), len(RESULTS) - len(failed), len(failed)))
    sys.exit(0 if not failed else 1)


if __name__ == "__main__":
    main()
