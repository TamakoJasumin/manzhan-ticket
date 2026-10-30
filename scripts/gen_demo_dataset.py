# -*- coding: utf-8 -*-
"""漫展票务 · 全量示例数据生成器（10 月 / 11 月 · 1 万用户规模）。

## 这个脚本解决什么问题
旧演示数据只有 20 个演示账号、49 个订单，管理端列表一页就翻完，
报表几乎是一条直线，安卓值班台的「今日」永远是 0。本脚本按真实转化率重铺一套
1 万用户的数据，使三端每一个状态分支都有可点的样本。

## 仓库里的 SQL 只有两份
- 初始化（建表 + 系统种子）：`manzhan-common/src/main/resources/db/migration/V1__baseline.sql`
- 填充（本脚本产出）      ：`docs/tests/seed_demo_data.sql`

分表分片只是中间物，写在 `.verify-tmp/gen/`（gitignore），
最终由 `write_bundle()` 合并成上面那一份填充 SQL。

## 用法
    python scripts/gen_demo_dataset.py --scale 10000            # 只生成填充 SQL
    python scripts/gen_demo_dataset.py --reset --scale 10000 --apply
    python scripts/gen_demo_dataset.py --verify                 # 42 项一致性校验
    python scripts/gen_demo_dataset.py --stats                  # 各表行数
    python scripts/gen_demo_dataset.py --seed-me 风             # 给自己的账号铺全状态样本

## 三条纪律
1. 本文件是开发库专用种子生成器，**严禁**用于 dev / remote / prod；
   涉个人身份的表（user / realname / pass / ticket.realname_id）全部是虚构数据。
2. 密文列用 local profile 的密钥现算，与 `SensitiveCrypto` 逐字节一致：
   已用库内既有密文反解验证（见 docs/tests/DEMO-DATASET.md）。
3. 填充 SQL 是纯 INSERT、不写 `flyway_schema_history`；在已有数据的库上执行前
   必须先清空业务表（`--reset`，或填充 SQL 末尾附录里的脚本）。

## 用法
    python scripts/gen_demo_dataset.py --scale 10000            # 只生成填充 SQL
    python scripts/gen_demo_dataset.py --reset --scale 10000 --apply
    python scripts/gen_demo_dataset.py --verify
    python scripts/gen_demo_dataset.py --seed-me 风

## 关键设计（为什么这样排时间）
- 时间锚点 = 运行当天（默认今天）。10/01–10/22 已结束、今天附近进行中、
  10 月下旬–11 月底在售/待审核 —— 三段式覆盖「历史报表 / 今日看板 / 未来预售」。
- `manzhan.job.enabled` 在 local 档默认 false（定时任务不注册），但生成器仍按
  「安全区」设置 expire_time：万一开任务，也不会把待支付/转让中/未使用票刷掉。
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import hmac
import json
import os
import random
import subprocess
import sys
import time
from datetime import date, datetime, timedelta

# =====================================================================
# 0. 环境与常量
# =====================================================================

MARIADB = r"C:\Program Files\MariaDB 12.1\bin\mariadb.exe"
DB = "manzhan_ticket"
DB_HOST, DB_PORT, DB_USER, DB_PWD = "127.0.0.1", "3306", "root", "root"

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# local profile 密钥（与 manzhan-api-*/application-local.yml 同值）
AES_KEY_B64 = os.environ.get("DEMO_AES_KEY_B64") or "bWFuemhhbi10MDMtbG9jYWwtMzJieXRlLWFlc2tleSE="
AES_KEY = base64.b64decode(AES_KEY_B64)
HMAC_KEY = (os.environ.get("DEMO_HMAC_KEY") or "manzhan-local-crypto-hmac-key-change-me-please").encode()
QR_SIGN_SECRET = (os.environ.get("DEMO_QR_SIGN_SECRET") or "manzhan-local-qr-sign-secret-change-me-please").encode()

# 真实微信账号（必须保留，否则本机重新登录后变成空账号）
REAL_USER_IDS = (2110995294366539777, 2110996857801744386)
KEEP_ADMIN_IDS = (1, 2, 3)

# 主键号段：3001 ~ 3099，19 位，与旧 90xx 段不重叠
ID_BASE = 1_000_000_000_000_000  # 乘数：前缀 * 1e15

# 按用户规模派生的绝对量（1 万用户时 = 800 / 3000 / 12000 / 800）
COUNTS = {}

# 图片资源（全部已存在于 uploads/，URL 形态见 UI-BASELINE：必须走 /api/public/file/**）
COVERS = [
    "/api/public/file/202610/895b152a21194944993f8e5daee41107.png",
    "/api/public/file/202610/dea486b0333d40c5a1b707fc5ead00c6.png",
    "/api/public/file/202610/d8f8f5f9ccfa4b12beefe8025a47a31f.png",
    "/api/public/file/202610/b7dbf1fb6a724b76a6d5d03cc6bd8421.png",
    "/api/public/file/202610/1921a0b5615a4522b1e5bf6e8e683be2.png",
    "/api/public/file/202610/789158a9d20c42a9a9d95da2300da4d9.png",
    "/api/public/file/cover/202610/demo-summer.png",
    "/api/public/file/cover/202610/demo-winter.png",
    "/api/public/file/202610/67624dd99ff44f9387d6b548fb8ef8ea.png",
    "/api/public/file/202610/4e72ac225de3432fb83313050754744f.png",
]

DETAIL_IMAGES = [
    "/api/public/file/202610/895b152a21194944993f8e5daee41107.png",
    "/api/public/file/202610/dea486b0333d40c5a1b707fc5ead00c6.png",
    "/api/public/file/202610/d8f8f5f9ccfa4b12beefe8025a47a31f.png",
    "/api/public/file/202610/b7dbf1fb6a724b76a6d5d03cc6bd8421.png",
    "/api/public/file/202610/1921a0b5615a4522b1e5bf6e8e683be2.png",
    "/api/public/file/202610/789158a9d20c42a9a9d95da2300da4d9.png",
    "/api/public/file/202610/4692708a47294292a0da6e8379784084.png",
    "/api/public/file/202610/7e7847b3aca54d129a12950ec29559b4.png",
    "/api/public/file/202610/0bb5a4bffa9e402baa206e0ade6f1d70.png",
    "/api/public/file/202610/167dd0f81c9f48f3bb79ea6b51bb2399.png",
    "/api/public/file/202610/602ace55b559440e818d390b51bb49cd.png",
    "/api/public/file/202610/3c6ccdd424eb4d1f862179990f18e5fb.png",
    "/api/public/file/202610/1a20b27ee5854996a574a861b12ecf2d.png",
    "/api/public/file/202610/4e72ac225de3432fb83313050754744f.png",
    "/api/public/file/202610/67624dd99ff44f9387d6b548fb8ef8ea.png",
]

AVATARS = [
    "/api/public/file/202610/18189bc397fa4a68af7923161201da88.png",
    "/api/public/file/202610/d9c33bba33964d5abab28d071478922d.png",
    "/api/public/file/202610/c432d3c530604ce1869ecbe83cc491e3.png",
    "/api/public/file/202610/461aabedf2fa43dea3d4da58d01b1f04.png",
    "/api/public/file/202610/655ad38e2fa74dac8887fc6460862f6c.png",
    "/api/public/file/202610/0be6abf3a1264ae18dbb8c3e3994c688.png",
    "/api/public/file/202610/c365c60f989e48f3bd5bf7b4ab55c42d.png",
    "/api/public/file/202610/f4c45ebd19554e658d4e3cbf130cbe33.png",
    "/api/public/file/202610/26bbe472579c4f7a877904d76dbee5fd.png",
    "/api/public/file/202610/e22372248081496889d7976d57b71fc4.png",
    "/api/public/file/202610/2f80bd00f3024cf4858bbad7787494de.png",
    "/api/public/file/202610/761010a3943d4fffa9fc7b9523e1699f.png",
    "/api/public/file/202610/be077d19f3dd4d939c9b688bad2a0265.png",
    "/api/public/file/202610/7aaf0b3173884c66a0142d1f94a06feb.png",
    "/api/public/file/202610/e6e5cd73ea424c8bbe4768da2aff9a52.png",
    "/api/public/file/202610/8143ab641ecc411080b3538ed99aa4d0.png",
    "/api/public/file/202610/d440ceb125a74609903b150ce6b56cf6.png",
    "/api/public/file/202610/6a5f10f1a0d74f03a21402eadf5a1f99.png",
    "/api/public/file/202610/0549895e87fa4a1bbb19fe30a1928c7a.png",
    "/api/public/file/202610/ad36f963ff874a1990a1409dc6c11628.png",
]

# 基线超管密码哈希（BCrypt）。新增的几个演示管理员复用同一哈希，
# 因此「密码与 admin 相同」永远成立，不需要在文档里写死明文。
ADMIN_PWD_HASH = "$2a$10$Yl1KMYbA/YA.S.3g7mndHOHbxcG7PSt2QwWP9We98BYcwtBn11p36"

# =====================================================================
# 1. 加密 / 签名（与 Java SensitiveCrypto / QrTokenService 逐字节对齐）
# =====================================================================

try:
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
except ImportError:  # pragma: no cover
    sys.exit("缺少 cryptography：请用 C:/Users/Admin/.workbuddy/binaries/python/envs/default/Scripts/python.exe 运行")


def enc(plain):
    """AES-256-GCM，输出 base64(iv12 ‖ ciphertext+tag)。"""
    if plain is None:
        return None
    iv = os.urandom(12)
    return base64.b64encode(iv + AESGCM(AES_KEY).encrypt(iv, plain.encode("utf-8"), None)).decode()


def hmac_hex(domain, plain):
    """HMAC-SHA256(独立密钥, 域前缀 + 规范化明文) 的十六进制小写。"""
    return hmac.new(HMAC_KEY, (domain + plain).encode("utf-8"), hashlib.sha256).hexdigest()


def hash_idcard(no):
    return hmac_hex("idcard:", no.replace(" ", "").upper())


def hash_phone(no):
    # 域前缀必须是 "phone"（不带冒号）：这是 UserAccountService#bindPhone 的运行时口径
    # （SensitiveCrypto.HASH_DOMAIN_PHONE）。早期这里误写成 "phone:"，导致演示数据的
    # phone_hash 与真实注册用户不一致、按手机号检索恒查不到。服务端检索做了双域兼容
    # （OrderService#pageOrders），但新生成的数据应当只有正确口径。
    return hmac_hex("phone", no.replace(" ", ""))


def mask_name(name):
    n = len(name)
    if n == 1:
        return "*"
    if n == 2:
        return name[0] + "*"
    return name[0] + "*" + name[-1]


def mask_idcard(no):
    if len(no) < 8:
        return None
    return no[:3] + "*" * (len(no) - 7) + no[-4:]


def mask_phone(no):
    return no[:3] + "****" + no[-4:]


_B64URL = lambda b: base64.urlsafe_b64encode(b).decode().rstrip("=")


def qr_token(version, code, kind, expire_epoch):
    """Base64Url(payload) + "." + Base64Url(HMAC-SHA256("v.t.k.e"))。"""
    payload = '{"v":%d,"t":"%s","k":"%s","e":%d}' % (version, code, kind, expire_epoch)
    sign_content = "%d.%s.%s.%d" % (version, code, kind, expire_epoch)
    sig = hmac.new(QR_SIGN_SECRET, sign_content.encode(), hashlib.sha256).digest()
    return _B64URL(payload.encode()) + "." + _B64URL(sig)


# =====================================================================
# 2. SQL 基础设施
# =====================================================================


def _retry(fn, tries=4, delay=1.5):
    """本机 FlClash TUN 偶发劫持 loopback，导致 2002 连接拒绝 —— 重试即可。"""
    last = None
    for i in range(tries):
        try:
            return fn()
        except RuntimeError as ex:
            last = ex
            if "2002" not in str(ex) and "10060" not in str(ex):
                raise
            time.sleep(delay * (i + 1))
    raise last


def run_sql(sql, timeout=900, database=None):
    """执行 SQL，返回 stdout（-N -B 制表符分隔）。

    ⚠️ database 默认值必须写成 None 再在函数体内取 DB —— 若写成 `database=DB`，
    默认参数会在**函数定义时**绑定，`--db` 改库后仍打到原库（真实踩过）。
    """
    db = database or DB

    def _go():
        cmd = [
            MARIADB, "-h" + DB_HOST, "-P" + DB_PORT, "-u" + DB_USER, "-p" + DB_PWD,
            "--skip-ssl", "--protocol=TCP", "--default-character-set=utf8mb4",
            "-N", "-B", "-D", db, "-e", sql,
        ]
        p = subprocess.run(cmd, capture_output=True, timeout=timeout)
        if p.returncode != 0:
            raise RuntimeError("SQL 失败：%s\n%s" % (sql[:400], p.stderr.decode("utf-8", "replace")[:800]))
        return p.stdout.decode("utf-8", "replace")
    return _retry(_go)


def run_file(path, timeout=1800):
    """把 SQL 分片喂给 mariadb CLI（避免超长命令行）。"""
    def _go():
        cmd = [
            MARIADB, "-h" + DB_HOST, "-P" + DB_PORT, "-u" + DB_USER, "-p" + DB_PWD,
            "--skip-ssl", "--protocol=TCP", "--default-character-set=utf8mb4", "-D", DB,
        ]
        with open(path, "rb") as fh:
            p = subprocess.run(cmd, stdin=fh, capture_output=True, timeout=timeout)
        if p.returncode != 0:
            raise RuntimeError("导入 %s 失败：%s" % (os.path.basename(path),
                                                    p.stderr.decode("utf-8", "replace")[:1000]))
    return _retry(_go)


def fetch_schema():
    """返回 {table: {'cols': [...], 'required': [...], 'generated': set()}}。"""
    sql = ("SELECT table_name, column_name, is_nullable, IFNULL(column_default,'\\0'), extra "
           "FROM information_schema.columns WHERE table_schema='%s' ORDER BY table_name, ordinal_position" % DB)
    out = run_sql(sql)
    schema = {}
    for line in out.splitlines():
        if not line.strip():
            continue
        tbl, col, nullable, default, extra = line.split("\t")
        # ⚠️ MySQL 8 对 `DEFAULT CURRENT_TIMESTAMP` 的列会在 EXTRA 里返回
        #    `DEFAULT_GENERATED`，它不是生成列；只认 VIRTUAL/STORED/PERSISTENT，
        #    否则会把 created_at/updated_at 误判为不可写列（本机 MariaDB 不返回该标记，
        #    所以这个坑只在真 MySQL 8 上暴露）。
        _extra = extra.upper()
        generated = ("VIRTUAL" in _extra or "PERSISTENT" in _extra
                     or "STORED GENERATED" in _extra)
        e = schema.setdefault(tbl, {"cols": [], "required": [], "generated": set()})
        if generated:
            e["generated"].add(col)
            continue
        e["cols"].append(col)
        if nullable == "NO" and default == "\\0" and "auto_increment" not in extra.lower():
            e["required"].append(col)
    return schema


def lit(v):
    """SQL 字面量。字符串统一走反斜杠转义（连接未开 NO_BACKSLASH_ESCAPES）。"""
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "1" if v else "0"
    if isinstance(v, (int, float)):
        return str(v)
    if isinstance(v, datetime):
        return "'" + v.strftime("%Y-%m-%d %H:%M:%S") + "'"
    if isinstance(v, date):
        return "'" + v.strftime("%Y-%m-%d") + "'"
    if isinstance(v, (dict, list)):
        v = json.dumps(v, ensure_ascii=False, separators=(",", ":"))
    s = str(v)
    s = (s.replace("\\", "\\\\").replace("'", "\\'")
         .replace("\n", "\\n").replace("\r", "\\r").replace("\x00", ""))
    return "'" + s + "'"


class Dataset:
    """按表缓存行，最后按插入顺序输出分片。"""

    # 插入顺序 = 依赖顺序（无物理外键，但保持语义可读）
    ORDER = [
        "admin_user", "admin_user_role",
        "user", "realname",
        "event", "event_session", "ticket_type", "event_image",
        "banner", "cms_config",
        "cart", "cart_item",
        "order", "order_item", "payment_record", "ticket",
        "refund_apply", "verify_record", "transfer_record",
        "pass_apply", "pass",
        "signup_item", "signup_record", "signup_material", "signup_checkin",
        "volunteer_profile", "volunteer_attendance",
        "message", "message_report",
        "coupon", "coupon_grant", "redeem_code", "notice",
        "verify_revoke_apply",
        "stock_adjust_log", "export_task",
        "admin_operation_log", "admin_login_log",
    ]

    def __init__(self, schema):
        self.schema = schema
        self.rows = {t: [] for t in self.ORDER}

    def add(self, table, row):
        self.rows[table].append(row)

    def extend(self, table, rows):
        self.rows[table].extend(rows)

    def write(self, out_dir):
        os.makedirs(out_dir, exist_ok=True)
        # 先清掉上一次的分片：某些表这次没有行时不会产出新文件，
        # 残留的旧分片会被 do_apply 一起导入（踩过：seed-me 复用了旧的 realname.sql）
        for f in os.listdir(out_dir):
            if f.endswith(".sql"):
                os.remove(os.path.join(out_dir, f))
        written = []
        for idx, table in enumerate(self.ORDER, 1):
            rows = self.rows.get(table) or []
            if not rows:
                continue
            meta = self.schema[table]
            keys = list(rows[0].keys())
            unknown = [k for k in keys if k not in meta["cols"]]
            if unknown:
                raise SystemExit("表 %s 出现未知列（可能写到了生成列）：%s" % (table, unknown))
            missing = [c for c in meta["required"] if c not in keys]
            if missing:
                raise SystemExit("表 %s 缺少 NOT NULL 列：%s" % (table, missing))
            path = os.path.join(out_dir, "%02d_%s.sql" % (idx, table))
            with open(path, "w", encoding="utf-8", newline="\n") as fh:
                fh.write("SET NAMES utf8mb4;\nSET UNIQUE_CHECKS = 0;\n")
                head = "INSERT INTO `%s` (%s) VALUES\n" % (
                    table, ", ".join("`%s`" % k for k in keys))
                buf = []
                for row in rows:
                    buf.append("(" + ", ".join(lit(row[k]) for k in keys) + ")")
                    if len(buf) >= 500:
                        fh.write(head + ",\n".join(buf) + ";\n")
                        buf = []
                if buf:
                    fh.write(head + ",\n".join(buf) + ";\n")
            written.append((table, len(rows), path, os.path.getsize(path)))
        return written


class Seq:
    """主键发号器：prefix * 1e15 + 递增序号。"""

    def __init__(self, prefix):
        self.base = prefix * ID_BASE
        self.n = 0

    def __call__(self):
        self.n += 1
        return self.base + self.n


# =====================================================================
# 3. 人名 / 手机号 / 证件号工具
# =====================================================================

SURNAME = list("林顾安白崔邵元岑江宋傅孟施温许沈陆苏程韩叶周吴郑何罗高谢唐冯")
GIVEN = ["晚晴", "舟", "宁", "微", "川", "野", "辞", "安", "年", "昭", "澜", "光", "云", "清",
         "和", "航", "照", "初", "晴", "念", "之", "悦", "铭", "珊", "泽", "瑜", "晗", "陌",
         "然", "越", "星", "语", "澄", "钰", "璇", "彦", "桐", "枢", "禾", "沧"]

NICK_A = ["晚晴", "南舟", "白团", "清和", "小薛", "亦航", "照野", "宋辞", "时安", "斯年",
          "白鹿", "知微", "延川", "元夕", "昭昭", "越越", "微尘", "听澜", "拾光", "万里",
          "孤舟", "寒山", "青柠", "半夏", "若水", "木木", "阿柚", "桃子", "柚子", "七夜",
          "玖月", "十七", "小满", "长歌", "扶苏", "云舒", "墨染", "浮生", "南栀", "初晴",
          "花卷", "云间", "山茶", "阿岚", "夏至", "青空", "星野", "冬木", "柊", "浅夏"]
NICK_B = ["不吃香菜", "想睡觉", "在赶稿", "爱看展", "不加糖", "要早睡", "在摸鱼", "打游戏",
          "拍照片", "的猫", "的相机", "在排队", "买了票", "来巡场", "在补妆", "蹲签绘",
          "的痛包", "在等车", "的超人", "蹲谷子", "在画稿", "想退圈", "在拆盒", "的痛车"]
NICK_TAIL = ["", "", "", "", "", "酱", "君", "7", "233", "00", "°", "·"]

# 身份证行政区划码：广西为主（南宁各区 + 区内主要城市），符合本地票务画像
REGIONS = ["450100", "450103", "450105", "450107", "450108", "450109", "450110", "450300"]
PHONE_PREFIX = ["138", "139", "150", "151", "186", "187", "199", "135", "136", "159"]

_ID_W = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
_ID_C = "10X98765432"


def id_check_digit(base17):
    s = sum(int(base17[i]) * _ID_W[i] for i in range(17))
    return _ID_C[s % 11]


class Faker:
    """固定种子的伪随机池，保证同 seed 可复现。"""

    def __init__(self, seed):
        self.rng = random.Random(seed)
        self.used_nick = set()
        self.used_phone = set()
        self.used_idcard = set()
        self.used_order_no = set()

    def nick(self):
        for _ in range(50):
            n = self.rng.choice(NICK_A) + self.rng.choice(NICK_B) + self.rng.choice(NICK_TAIL)
            if n not in self.used_nick:
                self.used_nick.add(n)
                return n
        n = self.rng.choice(NICK_A) + str(self.rng.randint(1000, 9999))
        self.used_nick.add(n)
        return n

    def real_name(self):
        return self.rng.choice(SURNAME) + self.rng.choice(GIVEN)

    def phone(self):
        for _ in range(200):
            p = self.rng.choice(PHONE_PREFIX) + "%08d" % self.rng.randint(0, 99999999)
            if p not in self.used_phone:
                self.used_phone.add(p)
                return p
        raise RuntimeError("手机号池耗尽")

    def idcard(self):
        for _ in range(500):
            region = self.rng.choice(REGIONS)
            y = self.rng.randint(1985, 2008)
            m = self.rng.randint(1, 12)
            d = self.rng.randint(1, 28)
            base17 = "%s%04d%02d%02d%03d" % (region, y, m, d, self.rng.randint(1, 999))
            no = base17 + id_check_digit(base17)
            if no not in self.used_idcard:
                self.used_idcard.add(no)
                return no
        raise RuntimeError("证件号池耗尽")

    def order_no(self, when):
        for _ in range(50):
            no = "MZ" + when.strftime("%Y%m%d") + "".join(
                str(self.rng.randint(0, 9)) for _ in range(8))
            if no not in self.used_order_no:
                self.used_order_no.add(no)
                return no
        raise RuntimeError("订单号池耗尽")

    def weighted(self, pairs):
        """pairs = [(value, weight), ...]"""
        total = sum(w for _, w in pairs)
        x = self.rng.random() * total
        for v, w in pairs:
            x -= w
            if x <= 0:
                return v
        return pairs[-1][0]


# =====================================================================
# 4. 活动剧本
# =====================================================================


def d(anchor, month, day, hour=9, minute=0):
    """按锚点年份构造日期（跨年时自动进位）。"""
    year = anchor.year
    if month < anchor.month - 6:  # 12 月等跨年场景
        year += 1
    return datetime(year, month, day, hour, minute)


def at(anchor, offset_days, hour=9, minute=0):
    """锚点 + N 天，返回该日的指定时刻（活动/场次/报名统一走这里）。

    为什么不用固定月日：脚本的契约是「锚点 = 运行当天」。日期一旦写死，
    换个日子重建就会让「今天必须有启用场次」必然失败（值班台/看板当天无数据）。
    """
    return (anchor + timedelta(days=offset_days)).replace(
        hour=hour, minute=minute, second=0, microsecond=0)


def season_word(month):
    """按月份给季节词（用于活动标题，始终与真实档期一致）。"""
    return {1: "冬日", 2: "冬日", 3: "春日", 4: "春日", 5: "夏日", 6: "夏日",
            7: "夏夜", 8: "夏夜", 9: "秋日", 10: "秋日", 11: "冬日", 12: "冬日"}[month]


def cn_month(month):
    """月份 → 中文（活动标题里出现「十月」这类词时用）。"""
    return "%d月" % month


def cn_xun(day):
    """日期 → 上旬/中旬/下旬。"""
    if day <= 10:
        return "上旬"
    if day <= 20:
        return "中旬"
    return "下旬"


def festival_window(anchor, month, day, length):
    """真实节日档期：取离锚点最近的该节日当天，向后 length 天。

    为什么节庆要锁真实日期：标题里写着「万圣夜」「双十一」「国庆」，
    活动就必须真办在 10/31、11/11、10/01 —— 否则会出现「双十一办在 11 月 3 日」。
    非节庆活动则随锚点滚动（见 spec 的相对偏移）。
    """
    cands = []
    for y in (anchor.year - 1, anchor.year, anchor.year + 1):
        try:
            cands.append(date(y, month, day))
        except ValueError:
            continue
    best = min(cands, key=lambda c: abs((c - anchor.date()).days))
    return best, best + timedelta(days=length - 1)


def prev_weekend(anchor, weeks=2):
    """锚点之前第 N 个周末的（周六, 周日）——「周末快闪」必须真的落在周末。"""
    # weekday(): 周一=0 … 周日=6；到最近周六的天数
    to_sat = (anchor.weekday() - 5) % 7
    sat = (anchor - timedelta(days=to_sat + 7 * (weeks - 1))).date()
    return sat, sat + timedelta(days=1)


def build_catalog(anchor, now=None):
    """返回 (events, sessions, ticket_types) 三个 list（未落库的纯剧本）。

    anchor = 赛季锚点（通常就是运行当天）；now = 生成时刻，用于把
    「开售窗口」收敛到当下之前（否则在售活动会算出未来的开售日，订单无处可下）。
    """
    if now is None:
        now = anchor
    # 场馆档案：南宁本地真实 POI（坐标取自腾讯位置服务，非编造）。
    # 每条含 address（真实街道地址）与 transit（就近地铁接驳文案），
    # 详情页「交通」段落直接引用，避免每个活动各写一句假交通。
    VENUES = {
        "EXPO_B": {
            "name": "南宁国际会展中心 B 区", "lng": 108.379797, "lat": 22.808795,
            "address": "南宁市青秀区民族大道 106 号",
            "transit": "地铁 1 号线「会展中心」站 B 出口步行约 5 分钟",
        },
        "ANIME_CITY": {
            "name": "南宁会展动漫城", "lng": 108.382629, "lat": 22.812426,
            "address": "南宁市青秀区民族大道 106 号南宁国际会展中心 A 区负一层",
            "transit": "地铁 1 号线「会展中心」站 B 出口下负一层即达",
        },
        "BAIYI": {
            "name": "百益上河城", "lng": 108.305896, "lat": 22.78737,
            "address": "南宁市江南区亭洪路 45 号",
            "transit": "地铁 2 号线「亭洪路」站 C 出口步行约 3 分钟",
        },
        "FENGLING": {
            "name": "凤岭万达广场", "lng": 108.427044, "lat": 22.817906,
            "address": "南宁市青秀区高坡岭路 3 号",
            "transit": "地铁 1 号线「百花岭」站 B 出口步行约 2 分钟",
        },
        "SHUIMINGYANG": {
            "name": "水明漾宴会中心（邕武地铁店）", "lng": 108.338338, "lat": 22.87719,
            "address": "南宁市西乡塘区安武大道 2 号",
            "transit": "地铁 3 号线「邕武路」站 A 出口步行约 3 分钟",
        },
        "SPORTS": {
            "name": "广西体育中心", "lng": 108.393611, "lat": 22.759818,
            "address": "南宁市良庆区五象大道 669 号",
            "transit": "地铁 4 号线「良庆大桥南」站转接驳车约 10 分钟",
        },
        "CULTURE": {
            "name": "广西文化艺术中心", "lng": 108.369381, "lat": 22.776993,
            "address": "南宁市良庆区龙堤路 12 号",
            "transit": "地铁 3 号线「总部基地」站转接驳车约 8 分钟",
        },
        "TIANXI": {
            "name": "南宁天禧万瑾酒店", "lng": 108.367421, "lat": 22.855514,
            "address": "南宁市兴宁区厢竹大道 65 号",
            "transit": "地铁 3 号线「长堽路」站转公交约 10 分钟",
        },
    }

    # 活动定义：key / 状态 / 类型 / 档期 / 售票窗口 / 热度权重 / 场馆键
    #
    # 档期有三种来源（见下方 schedule_of）：
    #   ① 节庆锁定：E2 万圣夜(10/31)、E3 双十一(11/11)、E6 国庆(10/01) —— 标题带节庆词，
    #      就必须真办在那天，故锁真实节日日期（离锚点最近的一次）。
    #   ② 相对锚点：其余活动按「锚点 + N 天」滚动，保证任何一天重建都有
    #      「今天正在进行的活动」（值班台/看板当天数据的前提）。
    #   ③ 周末反推：E7「周末市集」必须真的落在周六/周日。
    #
    # 标题一律由算出来的日期生成（title_of），避免「双十一办在 11 月 3 日」这类自相矛盾。
    spec = [
        # key, status, type, 档期规则, 开售(开始前N天), 权重, 场馆键, 面积, 标题模板, 副标题
        ("E1", "ON_SALE", "MIXED", ("rel", -2, 0), 30, 0.22, "EXPO_B", "26000㎡",
         "南宁{s}漫游 · ACG 嘉年华 {y}", "三天两夜，与 300 位同好一起巡场"),
        ("E2", "ON_SALE", "TICKET", ("fest", 10, 31, 2), 9, 0.12, "ANIME_CITY", "8000㎡",
         "万圣夜 · 南宁 Cosplay 狂欢夜", "coser 夜场限定，22 点熄灯"),
        ("E3", "ON_SALE", "TICKET", ("fest", 11, 11, 2), 30, 0.15, "BAIYI", "32000㎡",
         "双十一 · 壮乡国风动漫节", "国风国创双主题，签绘阵容 40+"),
        ("E4", "ON_SALE", "TICKET", ("rel", 23, 24), 30, 0.10, "FENGLING", "18000㎡",
         "{s}星轨 · 南宁同人志展", "同人志 / 谷子 / 痛包专区"),
        ("E5", "FINISHED", "TICKET", ("rel", -18, -17), 7, 0.10, "SHUIMINGYANG", "6000㎡",
         "南宁{s}漫游 · 前夜祭", "主展前的暖场小场"),
        ("E6", "FINISHED", "TICKET", ("fest", 10, 1, 3), 25, 0.20, "SPORTS", "40000㎡",
         "国庆 · 南宁动漫游戏展", "国庆档七天乐首站"),
        ("E7", "FINISHED", "SIGNUP", ("weekend",), 12, 0.06, "CULTURE", "5000㎡",
         "南宁周末 · 快闪市集", "纯报名制，摊位 60 家"),
        ("E8", "PENDING_REVIEW", "TICKET", ("rel", 30, 31), 18, 0.00, "TIANXI", "12000㎡",
         "{m}新番 · 南宁预热场", "新番联动，阵容待公布"),
        ("E9", "DRAFT", "MIXED", ("rel", 9, 10), 10, 0.00, "CULTURE", "15000㎡",
         "{m}南宁动漫周 · 预热场", "草稿：待定档期与阵容"),
        ("E10", "OFF_SHELF", "TICKET", ("rel", -13, -12), 9, 0.05, "FENGLING", "9000㎡",
         "{m}{x} · 南宁校园联动展", "因场地档期冲突已下架"),
    ]

    events, sessions, ttypes = [], [], []
    ev_seq = Seq(3003)
    ss_seq = Seq(3004)
    tt_seq = Seq(3005)

    # 票种模板：(名称, 类别, 单价分, 划线价, entry_limit, 库存占比, 状态, 绑定类型)
    tp_plan = {
        "E1": [("单日普通票", "NORMAL", 12800, 15800, 1, 0.42, "ON_SALE", "SINGLE_SESSION"),
               ("单日 VIP 票", "VIP", 32800, 38800, 6, 0.18, "ON_SALE", "SINGLE_SESSION"),
               ("三日通票", "NORMAL", 29800, 35800, 1, 0.26, "ON_SALE", "EVENT_WIDE"),
               ("首日限定票", "NORMAL", 16800, None, 1, 0.14, "SOLD_OUT", "SINGLE_SESSION")],
        "E2": [("夜场普通票", "NORMAL", 13800, 16800, 1, 0.70, "ON_SALE", "SINGLE_SESSION"),
               ("夜场 VIP 票", "VIP", 34800, None, 6, 0.30, "ON_SALE", "SINGLE_SESSION")],
        "E3": [("单日普通票", "NORMAL", 11800, 14800, 1, 0.50, "ON_SALE", "SINGLE_SESSION"),
               ("双日通票", "NORMAL", 21800, 25800, 1, 0.22, "ON_SALE", "EVENT_WIDE"),
               ("VIP 双日票", "VIP", 45800, 52800, 8, 0.18, "ON_SALE", "EVENT_WIDE"),
               # 「待开售」样本：状态 ON_SALE 但开售时间在未来，C 端应显示倒计时
               ("看台加座票（待开售）", "NORMAL", 8800, None, 1, 0.10, "ON_SALE", "SINGLE_SESSION")],
        "E4": [("单日票", "NORMAL", 9800, 12800, 1, 0.62, "ON_SALE", "SINGLE_SESSION"),
               ("VIP 优先入场票", "VIP", 26800, None, 4, 0.23, "ON_SALE", "SINGLE_SESSION"),
               ("早鸟票（已停售）", "NORMAL", 8800, None, 1, 0.15, "OFF_SHELF", "SINGLE_SESSION")],
        "E5": [("单日票", "NORMAL", 8800, None, 1, 0.80, "OFF_SHELF", "SINGLE_SESSION"),
               ("VIP 票", "VIP", 19800, None, 4, 0.20, "OFF_SHELF", "SINGLE_SESSION")],
        "E6": [("单日普通票", "NORMAL", 9800, 12800, 1, 0.50, "OFF_SHELF", "SINGLE_SESSION"),
               ("三日通票", "NORMAL", 22800, 28800, 1, 0.26, "OFF_SHELF", "EVENT_WIDE"),
               ("VIP 票", "VIP", 29800, None, 6, 0.24, "OFF_SHELF", "SINGLE_SESSION")],
        "E7": [],   # 纯报名活动，无票种
        "E8": [("预售普通票", "NORMAL", 10800, 13800, 1, 0.75, "DRAFT", "SINGLE_SESSION"),
               ("预售 VIP 票", "VIP", 28800, None, 4, 0.25, "DRAFT", "SINGLE_SESSION")],
        "E9": [("待定票档 A", "NORMAL", 9800, None, 1, 0.70, "DRAFT", "SINGLE_SESSION"),
               ("待定票档 B", "VIP", 24800, None, 4, 0.30, "DRAFT", "SINGLE_SESSION")],
        "E10": [("单日票", "NORMAL", 7800, None, 1, 0.80, "OFF_SHELF", "SINGLE_SESSION"),
                ("VIP 票", "VIP", 18800, None, 4, 0.20, "OFF_SHELF", "SINGLE_SESSION")],
    }

    # 各活动的库存规模（票根卡/上座率报表要看得到量感）
    stock_scale = {"E1": 4200, "E2": 1800, "E3": 3600, "E4": 2400,
                   "E5": 1600, "E6": 5200, "E7": 0, "E8": 2000, "E9": 1500, "E10": 1200}

    # 档期解析：按 spec 里的规则算出活动的起止日
    def schedule_of(rule):
        """返回 (start_date, end_date)；三种档期规则见 spec 注释。"""
        kind = rule[0]
        if kind == "rel":
            return (anchor + timedelta(days=rule[1])).date(), \
                   (anchor + timedelta(days=rule[2])).date()
        if kind == "fest":
            return festival_window(anchor, rule[1], rule[2], rule[3])
        if kind == "weekend":
            return prev_weekend(anchor, weeks=2)
        raise ValueError("未知档期规则: %r" % (rule,))

    # 标题按算出来的日期生成：{s}=季节词 {m}=月份 {x}=上旬/中旬/下旬 {y}=年份
    def title_of(tpl, start):
        return tpl.format(s=season_word(start.month), m=cn_month(start.month),
                          x=cn_xun(start.day), y=start.year)

    # 场次容量口径
    for idx, (key, status, etype, sched, sale_off, weight,
              venue_key, area, tpl, subtitle) in enumerate(spec):
        ev_id = ev_seq()
        venue = VENUES[venue_key]
        sd, ed = schedule_of(sched)
        start = datetime(sd.year, sd.month, sd.day, 9, 0)
        end = datetime(ed.year, ed.month, ed.day, 18, 0)
        # 售票窗口：一律按「活动开始前 N 天开售」。
        # 为什么不用锚点偏移：节庆活动的档期锁真实日期、不随锚点线性移动，
        # 用锚点偏移会算出「开售日晚于开始日」或在售活动根本没得卖。
        sale_start = start - timedelta(days=abs(sale_off))
        # 开售日必须早于开始日（否则没得卖）；对在售活动还必须不晚于「现在」
        # （否则订单无处可下，该活动的权重就白给了）。
        if sale_start >= start:
            sale_start = start - timedelta(days=3)
        if status == "ON_SALE" and sale_start > now:
            sale_start = now - timedelta(days=1)
        publish = sale_start if status in ("ON_SALE", "FINISHED", "OFF_SHELF") else None
        off_shelf = start - timedelta(days=1, hours=13) if status == "OFF_SHELF" else None
        title = title_of(tpl, sd)
        events.append({
            "id": ev_id, "key": key, "title": title, "subtitle": subtitle,
            "status": status, "event_type": etype, "start": start, "end": end,
            "sale_from": sale_start,
            "weight": weight, "city": "南宁", "venue": venue["name"], "area": area,
            "lng": venue["lng"], "lat": venue["lat"], "address": venue["address"],
            "transit": venue["transit"],
            "cover_url": COVERS[idx % len(COVERS)],
            "publish_time": publish, "off_shelf_time": off_shelf,
            "sort": 100 - idx * 5,
            "view_count": 0,  # 稍后按订单量回填
        })

        # ---------- 场次 ----------
        days = []
        cur = start.date()
        while cur <= end.date():
            days.append(cur)
            cur += timedelta(days=1)
        for di, day in enumerate(days):
            ss_id = ss_seq()
            is_today = (day == anchor.date())
            capacity = max(300, int(stock_scale.get(key, 0) / max(1, len(days))))
            sessions.append({
                "id": ss_id, "event_id": ev_id, "key": "%s-S%d" % (key, di + 1),
                "session_name": "%d月%d日（%s）" % (day.month, day.day,
                                                   ["全天场", "上午场", "下午场"][di % 3]),
                "session_date": day,
                "start_time": datetime(day.year, day.month, day.day, 9, 0),
                "end_time": datetime(day.year, day.month, day.day, 18, 0),
                "capacity": capacity,
                "checkin_rule": "DATE_MATCH" if di % 3 else "TIME_WINDOW",
                "checkin_start_time": datetime(day.year, day.month, day.day, 8, 30),
                "checkin_end_time": datetime(day.year, day.month, day.day, 17, 30),
                "entry_limit_default": 1,
                "status": "ENABLED",
                "sort": di + 1,
                "is_today": is_today,
            })
        # 每个在售活动额外挂一个停用场次（管理端「场次停用」分支）
        if status in ("ON_SALE", "FINISHED"):
            sessions.append({
                "id": ss_seq(), "event_id": ev_id, "key": "%s-SX" % key,
                "session_name": "%d月%d日夜场（已停用）" % (end.month, end.day),
                "session_date": end.date(),
                "start_time": datetime(end.year, end.month, end.day, 19, 0),
                "end_time": datetime(end.year, end.month, end.day, 22, 0),
                "capacity": 300,
                "checkin_rule": "TIME_WINDOW",
                "checkin_start_time": datetime(end.year, end.month, end.day, 18, 30),
                "checkin_end_time": datetime(end.year, end.month, end.day, 21, 30),
                "entry_limit_default": 1, "status": "DISABLED", "sort": 99, "is_today": False,
            })

        # ---------- 票种 ----------
        plans = tp_plan.get(key) or []
        ev_sessions = [x for x in sessions if x["event_id"] == ev_id and x["status"] == "ENABLED"]
        for pi, (name, cat, price, orig, entry, share, tt_status, bind) in enumerate(plans):
            if bind == "EVENT_WIDE":
                sess = None
            else:
                sess = ev_sessions[min(pi, len(ev_sessions) - 1)] if ev_sessions else None
            total = int(stock_scale.get(key, 0) * share)
            ttypes.append({
                "id": tt_seq(), "event_id": ev_id, "key": "%s-T%d" % (key, pi + 1),
                "session_id": sess["id"] if sess else None,
                "session_key": sess["key"] if sess else None,
                "session_bind_type": bind,
                "name": name, "ticket_category": cat,
                "price": price, "original_price": orig,
                "price_desc": "含限定周边礼包" if cat == "VIP" else None,
                "total_stock": total,
                "entry_limit": entry,
                "sale_start_time": sale_start,
                "sale_end_time": end,
                "limit_per_order": 6 if cat == "NORMAL" else 2,
                "limit_per_idcard": 1 if cat == "NORMAL" else 2,
                "limit_per_user": None,
                "limit_scope": "PER_TICKET_TYPE",
                "refund_rollback_stock": 0,
                "description": "凭电子票二维码入场，一人一票一证。",
                "purchase_notice": "入场须实名，请携带本人身份证件；票券不可转赠他人使用。",
                "sort": pi + 1,
                "status": tt_status,
            })
    # 「待开售」样本：开售时间放在锚点 +5 天，生成器不会为它造订单
    for t in ttypes:
        if "待开售" in t["name"]:
            t["sale_start_time"] = anchor + timedelta(days=5, hours=10)
    return events, sessions, ttypes


# =====================================================================
# 5. 用户层
# =====================================================================


def reg_day_weights(anchor):
    """注册日的相对热度（相对锚点的天数偏移）。

    形状保持原剧本的三段式：主展开幕前有一波冲高（现场排队买票），
    开幕当天是峰值，之后回落 —— 权重峰值与主展 E1 的档期对齐。
    窗口覆盖锚点前 45 天：最早一场活动（节庆档）开售在锚点前约 50 天，
    注册窗口太窄会把那一批订单整体丢弃。
    """
    # 基准曲线：越临近主展注册越密集（预售期 + 现场排队买票）
    curve = {}
    for off in range(-45, 25):
        if off < -25:
            # 远端：淡季，自然增长
            curve[off] = 0.4 + (off + 45) * 0.015
        elif off <= -6:
            curve[off] = 0.8 + (off + 25) * 0.08          # -25…-6 缓升（预热）
        elif off <= -3:
            curve[off] = { -5: 3.4, -4: 4.2, -3: 5.0 }[off]   # 开幕前冲高
        elif off <= 0:
            curve[off] = { -2: 3.6, -1: 3.0, 0: 4.6 }[off]    # 开幕当天峰值
        elif off <= 2:
            curve[off] = 3.2 - (off - 1) * 0.6            # 开幕后回落
        elif off <= 14:
            curve[off] = 1.8 + (off - 3) * 0.11           # 后续预售缓慢爬升
        elif off <= 16:
            curve[off] = { 15: 4.0, 16: 2.6 }[off]        # 二次冲高（节庆档）
        else:
            curve[off] = 2.0 - (off - 17) * 0.02          # 长尾
    days = []
    # 注册窗口：锚点前 45 天 ~ 锚点当天（未来的注册不产生订单）
    for off in range(-45, 1):
        cur = (anchor + timedelta(days=off)).date()
        days.append((cur, max(0.2, curve.get(off, 0.4))))
    return days


def build_users(fk, ds, scale, anchor, now):
    """生成用户 + 实名。返回 (users, rels_by_user, all_relnames)。"""
    user_seq, rel_seq = Seq(3001), Seq(3002)
    days = reg_day_weights(anchor)
    weights = [w for _, w in days]

    users, rels_by_user, all_rel = [], {}, []

    for i in range(scale):
        reg_day = fk.rng.choices(days, weights=weights, k=1)[0][0]
        created = datetime(reg_day.year, reg_day.month, reg_day.day,
                           fk.rng.randint(7, 23), fk.rng.randint(0, 59), fk.rng.randint(0, 59))
        if created > now:
            created = now - timedelta(minutes=fk.rng.randint(3, 600))

        uid = user_seq()
        status = fk.weighted([("NORMAL", 96.5), ("BANNED", 1.2), ("CANCELLED", 0.3)])
        verified = 1 if (status == "NORMAL" and fk.rng.random() < 0.78) else 0
        phone = fk.phone()
        has_phone = fk.rng.random() < 0.86
        last_login = min(now, created + timedelta(minutes=fk.rng.randint(1, 60 * 24 * 20)))

        ban_reason = ban_until = None
        if status == "BANNED":
            ban_reason = fk.rng.choice([
                "发布交易类留言，多次警告无效",
                "恶意刷单占用库存",
                "转让票券收取差价，违反转让规则",
                "盗用他人证件信息下单",
            ])
            ban_until = None if fk.rng.random() < 0.6 else now + timedelta(days=fk.rng.randint(3, 60))

        users.append({
            "id": uid,
            "user_no": "27" + "%09d" % (200000000 + i),
            "openid": "o" + "".join(fk.rng.choice("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_") for _ in range(27)),
            "unionid": None if fk.rng.random() < 0.55 else "u" + "%026d" % fk.rng.randint(0, 10 ** 26),
            "nickname": fk.nick(),
            "avatar_url": fk.rng.choice(AVATARS) if fk.rng.random() < 0.40 else None,
            "phone_cipher": enc(phone) if has_phone else None,
            "phone_hash": hash_phone(phone) if has_phone else None,
            "phone_mask": mask_phone(phone) if has_phone else None,
            "status": status,
            "ban_reason": ban_reason,
            "ban_until": ban_until,
            "realname_verified": verified,
            "last_login_at": last_login,
            "register_source": "MINIAPP",
            "created_at": created,
            "updated_at": last_login,
            "created_by": uid,
            "updated_by": uid,
            "version": 0,
            "deleted": 0,
        })

        # ---------- 实名 ----------
        mine = []
        if verified:
            for k in range(2 if fk.rng.random() < 0.35 else 1):
                rid = rel_seq()
                name = fk.real_name()
                no = fk.idcard()
                t = created + timedelta(minutes=fk.rng.randint(5, 60 * 24 * 3))
                row = {
                    "id": rid, "user_id": uid,
                    "real_name_cipher": enc(name), "real_name_mask": mask_name(name),
                    "id_type": fk.weighted([("ID_CARD", 92.0), ("PASSPORT", 3.0),
                                            ("HK_MACAO_PASS", 2.0), ("TAIWAN_PASS", 1.5),
                                            ("FOREIGNER_PERM", 1.0), ("OTHER", 0.5)]),
                    "id_card_cipher": enc(no), "id_card_hash": hash_idcard(no),
                    "id_card_mask": mask_idcard(no),
                    "verify_status": "VERIFIED", "verify_channel": "MANUAL_AUDIT",
                    "verify_time": t + timedelta(minutes=fk.rng.randint(1, 240)),
                    "is_default": 1 if k == 0 else 0,
                    "last_used_at": None,
                    "created_at": t, "updated_at": t,
                    "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
                }
                mine.append(row)
                all_rel.append(row)
        else:
            if fk.rng.random() < 0.55:
                rid = rel_seq()
                name = fk.real_name()
                no = fk.idcard()
                t = created + timedelta(minutes=fk.rng.randint(10, 60 * 24 * 5))
                vs = fk.weighted([("UNVERIFIED", 0.80), ("FAILED", 0.20)])
                row = {
                    "id": rid, "user_id": uid,
                    "real_name_cipher": enc(name), "real_name_mask": mask_name(name),
                    "id_type": "ID_CARD",
                    "id_card_cipher": enc(no), "id_card_hash": hash_idcard(no),
                    "id_card_mask": mask_idcard(no),
                    "verify_status": vs,
                    "verify_channel": None if vs == "UNVERIFIED" else "MANUAL_AUDIT",
                    "verify_time": None,
                    "is_default": 1, "last_used_at": None,
                    "created_at": t, "updated_at": t,
                    "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
                }
                mine.append(row)
                all_rel.append(row)
        rels_by_user[uid] = mine

    ds.extend("user", users)
    for r in all_rel:
        ds.add("realname", r)
    return users, rels_by_user, all_rel


# =====================================================================
# 6. 交易层：订单 / 明细 / 支付 / 票券 / 核销 / 退款 / 转让
# =====================================================================


def build_orders(fk, ds, users, rels_by_user, all_rel, events, sessions, ttypes, anchor, now, scale):
    """生成订单链路。返回统计 dict（供后续模块引用）。"""
    o_seq, oi_seq, pay_seq, tk_seq, vr_seq = (
        Seq(3012), Seq(3013), Seq(3014), Seq(3016), Seq(3017))
    refund_seq, transfer_seq = Seq(3015), Seq(3020)

    sess_by_key = {s["key"]: s for s in sessions}
    tt_by_event = {}
    for t in ttypes:
        tt_by_event.setdefault(t["event_id"], []).append(t)

    # 买家池：NORMAL 且年龄/状态可下单
    buyers = [u for u in users if u["status"] == "NORMAL"]
    # 42% 的用户下过单；其中 12% 复购
    n_buyers = int(len(buyers) * 0.42)
    chosen = fk.rng.sample(buyers, n_buyers)
    buyer_pool = list(chosen)
    for b in chosen:
        if fk.rng.random() < 0.12:
            buyer_pool.append(b)
    for b in chosen[: int(len(chosen) * 0.05)]:
        buyer_pool.append(b)  # 少量三单用户

    order_count = int(scale * 0.6)
    if len(buyer_pool) < order_count:
        buyer_pool += [fk.rng.choice(chosen) for _ in range(order_count - len(buyer_pool))]
    fk.rng.shuffle(buyer_pool)
    buyer_pool = buyer_pool[:order_count]

    sale_events = [e for e in events if e["weight"] > 0 and tt_by_event.get(e["id"])]
    ev_weights = [e["weight"] for e in sale_events]

    dedup_used = set()          # (realname_id, session_id|0, category)
    verified_rel = [r for r in all_rel if r["verify_status"] == "VERIFIED"]
    user_by_id = {u["id"]: u for u in users}

    orders, items, payments, tickets = [], [], [], []
    verify_rows, refund_rows, transfer_rows = [], [], []

    # 今日场次（喂看板 / 值班台）
    today_sessions = [s for s in sessions if s["is_today"] and s["status"] == "ENABLED"]

    def alloc_realname(uid, sess_id, category):
        mine = rels_by_user.get(uid) or []
        cands = [r for r in mine if r["verify_status"] == "VERIFIED"]
        for r in cands:
            k = (r["id"], sess_id or 0, category)
            if k not in dedup_used:
                dedup_used.add(k)
                return r
        for _ in range(40):
            r = fk.rng.choice(verified_rel)
            k = (r["id"], sess_id or 0, category)
            if k not in dedup_used:
                dedup_used.add(k)
                return r
        raise RuntimeError("实名池不足，无法分配唯一票券")

    coupon_orders = []   # 用了券的订单（供 coupon_grant 回填）
    discount_amounts = [3000, 2000, 1500, 5000]

    for _ in range(order_count):
        ev = fk.rng.choices(sale_events, weights=ev_weights, k=1)[0]
        finished = ev["end"] < now
        lo = ev["sale_from"]
        hi = min(now - timedelta(minutes=2), ev["end"] - timedelta(hours=2))
        if hi <= lo:
            continue
        span = (hi - lo).total_seconds()
        # 下单时间偏向后段（临场购票更集中）
        order_time = lo + timedelta(seconds=span * (fk.rng.random() ** 0.55))

        uid = fk.rng.choice(buyer_pool)["id"]
        # 下单早于注册的用户不合理 —— 换成注册更早的人
        u = user_by_id[uid]
        if u["created_at"] > order_time:
            for _ in range(10):
                uid = fk.rng.choice(buyer_pool)["id"]
                u = user_by_id[uid]
                if u["created_at"] <= order_time:
                    break
            else:
                continue

        if finished:
            status = fk.weighted([("COMPLETED", .84), ("REFUNDED", .10),
                                  ("REFUND_APPLYING", .04), ("CLOSED", .02)])
        else:
            status = fk.weighted([("PAID", .74), ("PENDING_PAY", .08), ("CLOSED", .08),
                                  ("REFUNDED", .04), ("REFUND_APPLYING", .06)])

        oid = o_seq()
        order_no = fk.order_no(order_time)
        is_paid = status in ("PAID", "COMPLETED", "REFUNDED", "REFUND_APPLYING")
        pay_time = order_time + timedelta(seconds=fk.rng.randint(20, 600)) if is_paid else None
        expire_time = order_time + timedelta(minutes=15)
        if status == "PENDING_PAY" and fk.rng.random() < 0.60:
            expire_time = now + timedelta(days=7)   # 安全区样本：不被超时任务关掉（PLAN §2.6）

        # ---------- 明细与票券 ----------
        ev_types = [t for t in tt_by_event[ev["id"]]
                    if t["status"] != "DRAFT" and (not t["sale_start_time"] or t["sale_start_time"] <= now)]
        if not ev_types:
            continue
        n_items = 1 if fk.rng.random() < 0.68 else 2
        picked = fk.rng.sample(ev_types, min(n_items, len(ev_types)))

        item_rows, ticket_rows, order_total = [], [], 0
        for tt in picked:
            qty = fk.weighted([(1, .52), (2, .30), (3, .12), (4, .06)])
            qty = min(qty, tt["limit_per_order"])
            amount = tt["price"] * qty
            order_total += amount
            iid = oi_seq()
            item_rows.append({
                "id": iid, "order_id": oid, "order_no": order_no, "user_id": uid,
                "event_id": ev["id"], "session_id": tt["session_id"],
                "ticket_type_id": tt["id"], "ticket_type_name": tt["name"],
                "session_name": sess_by_key[tt["session_key"]]["session_name"] if tt["session_key"] else None,
                "ticket_category": tt["ticket_category"],
                "unit_price": tt["price"], "quantity": qty, "total_amount": amount,
                "ticket_count": qty if is_paid else 0,
                "refund_quantity": qty if status == "REFUNDED" else 0,
                "entry_limit_snapshot": tt["entry_limit"],
                "created_at": order_time, "updated_at": pay_time or order_time,
                "created_by": uid, "updated_by": uid, "version": 0,
            })

            if is_paid:
                sess = sess_by_key[tt["session_key"]] if tt["session_key"] else None
                tk_expire = sess["end_time"] if sess else ev["end"]
                for _q in range(qty):
                    rn = alloc_realname(uid, tt["session_id"], tt["ticket_category"])
                    tid = tk_seq()
                    tno = "TK" + order_time.strftime("%Y%m%d") + "%06d" % (tk_seq.n)
                    # 票券状态：由订单状态 + 活动阶段共同决定
                    if status == "REFUNDED":
                        t_status, void_reason = "VOIDED", "REFUND"
                    elif status == "COMPLETED":
                        t_status, void_reason = fk.weighted(
                            [("USED", .82), ("EXPIRED", .13), ("VOIDED", .05)]), None
                        if t_status == "VOIDED":
                            void_reason = "ADMIN_VOID"
                    else:
                        t_status, void_reason = "UNUSED", None
                    ticket_rows.append({
                        "id": tid, "ticket_no": tno,
                        "qr_token": qr_token(1, tno, "TICKET", int(tk_expire.timestamp())),
                        "qr_version": 1, "user_id": uid, "order_id": oid, "order_item_id": iid,
                        "event_id": ev["id"], "session_id": tt["session_id"],
                        "ticket_type_id": tt["id"], "ticket_type_name": tt["name"],
                        "session_name": sess["session_name"] if sess else None,
                        "ticket_category": tt["ticket_category"],
                        "realname_id": rn["id"], "realname_mask": rn["real_name_mask"],
                        "used_count": 0, "entry_limit": tt["entry_limit"],
                        "status": t_status,
                        "void_reason": void_reason,
                        "void_admin_id": 1 if (t_status == "VOIDED" and void_reason == "ADMIN_VOID") else None,
                        "void_time": (pay_time + timedelta(days=1)) if t_status == "VOIDED" else None,
                        "first_verify_time": None, "used_at": None,
                        "expire_time": tk_expire, "transfer_id": None, "transfer_count": 0,
                        "source": "PURCHASE", "remark": None,
                        "created_at": pay_time, "updated_at": pay_time,
                        "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
                        "_ev_key": ev["key"], "_sess_id": tt["session_id"],
                        "_cat": tt["ticket_category"], "_sess": sess,
                        "_rn_id": rn["id"],
                    })

        # 券抵扣
        discount = 0
        if is_paid and fk.rng.random() < 0.09 and order_total > 6000:
            discount = fk.rng.choice(discount_amounts)
            if discount >= order_total:
                discount = order_total - 1000

        pay_amount = order_total - discount
        finish_time = ev["end"] if status == "COMPLETED" else None
        refunded = pay_amount if status == "REFUNDED" else 0

        orders.append({
            "id": oid, "order_no": order_no, "user_id": uid, "event_id": ev["id"],
            "total_amount": order_total, "discount_amount": discount,
            "pay_amount": pay_amount, "paid_amount": pay_amount if is_paid else 0,
            "refunded_amount": refunded,
            "item_count": len(item_rows), "ticket_count": len(ticket_rows),
            "status": status, "pay_type": "WXPAY" if is_paid else None,
            "pay_time": pay_time, "expire_time": expire_time,
            "close_time": order_time + timedelta(minutes=15) if status == "CLOSED" else None,
            "close_reason": "支付超时自动关闭（BR-ORD-002）" if status == "CLOSED" else None,
            "finish_time": finish_time,
            "contact_name": fk.real_name(),
            "contact_phone_mask": u["phone_mask"],
            "user_remark": fk.rng.choice([None, None, None, "和朋友一起去看展", "麻烦出票快一点",
                                          "同行一人临时有事", "帮家人买的"]),
            "admin_remark": None,
            "source": "MINIAPP",
            "created_at": order_time, "updated_at": pay_time or order_time,
            "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            "_status": status, "_ev": ev, "_discount": discount,
        })
        items.extend(item_rows)
        tickets.extend(ticket_rows)

        if is_paid:
            payments.append({
                "id": pay_seq(), "order_id": oid, "order_no": order_no, "user_id": uid,
                "out_trade_no": order_no,
                "transaction_id": "4200" + order_time.strftime("%Y%m%d%H%M%S") + "%06d" % pay_seq.n,
                "amount": pay_amount, "pay_type": "WXPAY",
                "status": {"PAID": "SUCCESS", "COMPLETED": "SUCCESS",
                           "REFUNDED": "REFUNDED", "REFUND_APPLYING": "SUCCESS"}[status],
                "trade_state": "SUCCESS", "openid": u["openid"],
                "bank_type": fk.rng.choice(["CFT", "LQT", "OTHERS"]),
                "notify_id": "notify-" + "%016d" % pay_seq.n,
                "callback_content": '{"result_code":"SUCCESS","trade_state":"SUCCESS"}',
                "callback_time": pay_time + timedelta(seconds=fk.rng.randint(1, 30)),
                "created_at": order_time, "updated_at": pay_time,
                "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            })
        elif status in ("PENDING_PAY", "CLOSED"):
            payments.append({
                "id": pay_seq(), "order_id": oid, "order_no": order_no, "user_id": uid,
                "out_trade_no": order_no, "transaction_id": None,
                "amount": pay_amount, "pay_type": "WXPAY",
                "status": "PENDING" if status == "PENDING_PAY" else "CLOSED",
                "trade_state": "NOTPAY" if status == "PENDING_PAY" else "CLOSED",
                "openid": u["openid"], "bank_type": None, "notify_id": None,
                "callback_content": None, "callback_time": None,
                "created_at": order_time, "updated_at": order_time,
                "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            })

        if discount:
            coupon_orders.append((oid, uid, discount, pay_time))

        # ---------- 退款申请 ----------
        if status in ("REFUNDED", "REFUND_APPLYING"):
            stage = ("REFUNDED" if status == "REFUNDED" else
                     fk.weighted([("APPLIED", .34), ("FIRST_APPROVED", .26),
                                  ("APPROVED", .14), ("REFUNDING", .09), ("FAILED", .17)]))
            rtime = pay_time + timedelta(hours=fk.rng.randint(2, 240))
            if rtime > now:
                rtime = now - timedelta(hours=fk.rng.randint(1, 24))
            first_rv = fk.rng.choice([2, 3004])   # operator / auditor
            final_rv = fk.rng.choice([1, 3005])    # admin / finance
            approved = stage in ("APPROVED", "REFUNDING", "REFUNDED", "FAILED")
            # 已提交到微信的退款才需要商户退款单号；FAILED 是重试耗尽，同样已提交过
            submitted = stage in ("REFUNDING", "REFUNDED", "FAILED")
            out_refund_no = ("RFX" + rtime.strftime("%Y%m%d") + "%08d" % refund_seq.n) if submitted else None
            wx_status = {"REFUNDED": "SUCCESS", "REFUNDING": "PROCESSING", "FAILED": "ABNORMAL"}.get(stage)
            refund_rows.append({
                "id": refund_seq(),
                "refund_no": "RF" + rtime.strftime("%Y%m%d") + "%08d" % refund_seq.n,
                "order_id": oid, "order_no": order_no, "user_id": uid, "event_id": ev["id"],
                "apply_amount": pay_amount,
                "actual_amount": pay_amount if approved else None,
                "reason_type": fk.weighted([("CHANGE_PLAN", .40), ("BUY_MISTAKE", .22),
                                            ("EVENT_CHANGE", .10), ("DUPLICATE", .10),
                                            ("OTHER", .18)]),
                "reason": fk.rng.choice([
                    "行程有变，无法到场", "买错场次了，想换第二天",
                    "同行朋友临时有事去不了", "重复下单，多买了一单",
                    "单位临时安排出差", "身体不适，医生建议休息",
                    "活动时间与考试冲突",
                ]),
                "evidence_urls": None,
                "status": stage,
                "first_reviewer_id": first_rv if stage != "APPLIED" else None,
                "first_review_time": (rtime + timedelta(hours=fk.rng.randint(1, 12))) if stage != "APPLIED" else None,
                "first_review_opinion": "材料齐全，同意退票" if stage != "APPLIED" else None,
                "final_reviewer_id": final_rv if approved else None,
                "final_review_time": (rtime + timedelta(hours=fk.rng.randint(13, 30))) if approved else None,
                "final_review_opinion": "复核通过，按原路退回" if approved else None,
                "out_refund_no": out_refund_no,
                "wx_refund_id": ("5030" + rtime.strftime("%Y%m%d") + "%010d" % refund_seq.n) if submitted else None,
                "wx_refund_status": wx_status,
                "refund_time": (rtime + timedelta(hours=fk.rng.randint(31, 48))) if stage == "REFUNDED" else None,
                "fail_reason": "微信退款接口返回 SYSTEMERROR，已达最大重试次数，待人工处理"
                               if stage == "FAILED" else None,
                "retry_count": 5 if stage == "FAILED" else (1 if stage == "REFUNDING" else 0),
                "stock_rollback": 0,
                "remark": None,
                "created_at": rtime, "updated_at": rtime,
                "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            })

    # ---------- 被驳回的退款申请：订单状态不变，供「驳回」分支测试 ----------
    rejectable = [o for o in orders if o["_status"] in ("PAID", "COMPLETED")]
    fk.rng.shuffle(rejectable)
    for o in rejectable[:max(3, int(len(rejectable) * 0.03))]:
        rt = (o["pay_time"] or o["created_at"]) + timedelta(hours=fk.rng.randint(3, 96))
        if rt > now:
            rt = now - timedelta(hours=fk.rng.randint(2, 30))
        first_t = rt + timedelta(hours=fk.rng.randint(1, 10))
        final_t = first_t + timedelta(hours=fk.rng.randint(2, 20))
        refund_rows.append({
            "id": refund_seq(),
            "refund_no": "RF" + rt.strftime("%Y%m%d") + "%08d" % refund_seq.n,
            "order_id": o["id"], "order_no": o["order_no"], "user_id": o["user_id"],
            "event_id": o["event_id"],
            "apply_amount": o["pay_amount"], "actual_amount": None,
            "reason_type": fk.weighted([("CHANGE_PLAN", .5), ("BUY_MISTAKE", .3), ("OTHER", .2)]),
            "reason": fk.rng.choice(["临时有事去不了", "买错了场次", "朋友不去了"]),
            "evidence_urls": None, "status": "REJECTED",
            "first_reviewer_id": 2, "first_review_time": first_t,
            "first_review_opinion": "符合退款条件，转复核",
            "final_reviewer_id": 1, "final_review_time": final_t,
            "final_review_opinion": fk.rng.choice([
                "距活动开始不足 48 小时，按规则不予退款",
                "该订单已入场核销，不支持退款",
                "已超过退款申请时限",
            ]),
            "out_refund_no": None, "wx_refund_id": None, "wx_refund_status": None,
            "refund_time": None, "fail_reason": None, "retry_count": 0,
            "stock_rollback": 0, "remark": None,
            "created_at": rt, "updated_at": final_t,
            "created_by": o["user_id"], "updated_by": 1, "version": 0, "deleted": 0,
        })

    # ---------- 票券状态后处理：活动阶段驱动的流转 ----------
    for t in tickets:
        sess = t["_sess"]
        ev_key = t["_ev_key"]
        is_future = (sess["session_date"] if sess else None)
        if t["status"] != "UNUSED":
            continue
        ph = "future"
        if sess is not None:
            if sess["session_date"] < anchor.date():
                ph = "past"
            elif sess["session_date"] == anchor.date():
                ph = "today"
        else:
            ev = next(e for e in events if e["key"] == ev_key)
            if ev["end"].date() < anchor.date():
                ph = "past"

        if ph == "past":
            r = fk.rng.random()
            if r < 0.55:
                t["status"] = "EXPIRED"
            else:
                t["status"] = "USED"
        elif ph == "today":
            # 多次入场票今天刚开场，按「尚未核验」处理 —— 避免出现
            # status=USED 但 used_count < entry_limit 的语义冲突（UNUSED 才代表「仍可入场」）
            if t["entry_limit"] == 1 and fk.rng.random() < 0.52:
                t["status"] = "USED"
        # future 保持 UNUSED

    # ---------- 核销记录 ----------
    revoke_candidates = []
    admin_names = {1: "超级管理员", 2: "运营", 3: "核销员", 3004: "审核员01", 3005: "财务01"}
    for t in tickets:
        if t["status"] not in ("USED",):
            continue
        sess = t["_sess"]
        base = (datetime(sess["session_date"].year, sess["session_date"].month,
                         sess["session_date"].day, 8, 30) if sess else t["created_at"])
        if sess and sess["session_date"] == anchor.date():
            vt = now - timedelta(minutes=fk.rng.randint(4, 85))
            if vt < base:
                vt = base + timedelta(minutes=fk.rng.randint(0, 15))
        else:
            vt = base + timedelta(minutes=fk.rng.randint(0, 540))

        # 「多次入场」票：USED 即代表次数用尽，故核验条数 = entry_limit
        # （partial 用尽应保持 UNUSED —— 见 schema 注释与 BUSINESS-RULES D5）
        entries = max(1, t["entry_limit"])

        for e in range(entries):
            seq_n = e + 1
            vtime = vt + timedelta(minutes=e * fk.rng.randint(90, 200))
            verify_rows.append({
                "id": vr_seq(), "ticket_id": t["id"], "ticket_no": t["ticket_no"],
                "user_id": t["user_id"], "event_id": t["event_id"],
                "session_id": t["session_id"], "entry_seq": seq_n,
                "verify_method": fk.weighted([("CAMERA", .62), ("SCANNER", .30), ("MANUAL", .08)]),
                "verify_channel": fk.weighted([("MOBILE", .55), ("PC", .45)]),
                "verify_admin_id": fk.rng.choice([3, 3004]),
                "verify_admin_name": admin_names.get(3, "核销员"),
                "verify_time": vtime,
                "verify_ip": "192.168.%d.%d" % (fk.rng.randint(0, 8), fk.rng.randint(2, 250)),
                "device_info": fk.rng.choice(["Xiaomi 14 / Android 14", "iPhone 15 / iOS 18",
                                              "PC / Chrome 141", "OPPO Find X7 / Android 15"]),
                "is_revoked": 0, "revoke_admin_id": None, "revoke_admin_name": None,
                "revoke_time": None, "revoke_reason": None, "revoke_ip": None,
                "created_at": vtime,
            })
            t["used_count"] = seq_n
            t["first_verify_time"] = t["first_verify_time"] or vtime
            t["used_at"] = vtime
            if sess and sess["session_date"] == anchor.date() and fk.rng.random() < 0.02:
                revoke_candidates.append((t, verify_rows[-1]))

    # 撤销核销（现场刚核销就撤，票回到待使用；供 ADM-G03 / 撤销申请审批测试）
    for t, vr in revoke_candidates[:12]:
        vr["is_revoked"] = 1
        vr["revoke_admin_id"] = 1
        vr["revoke_admin_name"] = "超级管理员"
        vr["revoke_time"] = vr["verify_time"] + timedelta(minutes=fk.rng.randint(3, 30))
        vr["revoke_reason"] = fk.rng.choice(["客人重复排队，误扫", "设备误读相邻二维码",
                                             "老人儿童需人工通道放行"])
        vr["revoke_ip"] = "192.168.1.%d" % fk.rng.randint(2, 250)
        t["status"] = "UNUSED"
        t["used_count"] = 0
        t["first_verify_time"] = None
        t["used_at"] = None
        t["expire_time"] = now + timedelta(days=30)   # 不被过期任务吃掉

    # ---------- 转让（仅未来场次） ----------
    future_tickets = [t for t in tickets if t["status"] == "UNUSED" and t["_sess"]
                      and t["_sess"]["session_date"] > anchor.date()]
    fk.rng.shuffle(future_tickets)
    t_from = transfer_seq
    t_status_plan = [("PENDING", .40), ("CLAIMED", .30), ("CANCELLED", .18), ("EXPIRED", .12)]

    def pick_recipient(sess_id, category, exclude_uid):
        for _ in range(80):
            u2 = fk.rng.choice(buyers)
            if u2["id"] == exclude_uid:
                continue
            rels = [r for r in (rels_by_user.get(u2["id"]) or []) if r["verify_status"] == "VERIFIED"]
            if not rels:
                continue
            r2 = rels[0]
            if (r2["id"], sess_id or 0, category) in dedup_used:
                continue
            return u2, r2
        return None, None

    for t in future_tickets:
        if t_from.n >= 150:
            break
        if fk.rng.random() > 0.16:
            continue
        st = fk.weighted(t_status_plan)
        init = t["created_at"] + timedelta(hours=fk.rng.randint(3, 240))
        if init > now - timedelta(hours=2):
            init = now - timedelta(hours=fk.rng.randint(2, 20))
        tr_id = t_from()
        rec = {
            "id": tr_id,
            "transfer_no": "TR" + init.strftime("%Y%m%d") + "%08d" % (t_from.n),
            "ticket_id": t["id"], "ticket_no": t["ticket_no"], "event_id": t["event_id"],
            "from_user_id": t["user_id"], "from_realname_id": t["_rn_id"],
            "to_user_id": None, "to_realname_id": None, "to_realname_mask": None,
            "transfer_code": "tc_" + hashlib.md5(("%d-%s" % (tr_id, t["ticket_no"])).encode()).hexdigest()[:24],
            "status": st,
            "expire_time": init + timedelta(days=7), "initiate_time": init,
            "claim_time": None, "remark": None,
            "created_at": init, "updated_at": init,
            "created_by": t["user_id"], "updated_by": t["user_id"], "version": 0, "deleted": 0,
        }
        if st == "CLAIMED":
            # 受让方必须是「该场次该票种还没有票」的人，否则一证一票唯一键会撞
            u2, r2 = pick_recipient(t["session_id"], t["_cat"], t["user_id"])
            if u2 is None:
                st = "CANCELLED"
                rec["status"] = "CANCELLED"
                t["transfer_count"] = 1
            else:
                dedup_used.discard((t["_rn_id"], t["session_id"] or 0, t["_cat"]))
                dedup_used.add((r2["id"], t["session_id"] or 0, t["_cat"]))
                rec["claim_time"] = init + timedelta(hours=fk.rng.randint(1, 48))
                rec["to_user_id"] = u2["id"]
                rec["to_realname_id"] = r2["id"]
                rec["to_realname_mask"] = r2["real_name_mask"]
                rec["updated_at"] = rec["claim_time"]
                t["status"] = "TRANSFERRED"
                t["transfer_count"] = 1
                t["transfer_id"] = tr_id
                t["user_id"] = u2["id"]
                t["_rn_id"] = r2["id"]
                t["realname_id"] = r2["id"]
                t["realname_mask"] = r2["real_name_mask"]
                t["source"] = "TRANSFER"
                t["remark"] = "官方转让受让所得（BR-TR-003）"
        elif st == "PENDING":
            t["status"] = "TRANSFERRING"
            t["transfer_count"] = 1
            t["transfer_id"] = tr_id
            rec["expire_time"] = now + timedelta(days=5)   # 安全区：不被转让过期任务吃掉
        else:
            t["transfer_count"] = 1
            if st == "EXPIRED":
                rec["expire_time"] = now - timedelta(hours=fk.rng.randint(2, 72))
        transfer_rows.append(rec)

    # ---------- 票种库存回填（必须在剥离临时键之前：要读 order._status）----------
    sold = {}
    locked = {}
    for t in tickets:
        sold[t["ticket_type_id"]] = sold.get(t["ticket_type_id"], 0) + 1
    pending_ids = {o["id"] for o in orders if o["_status"] == "PENDING_PAY"}
    for it in items:
        if it["order_id"] in pending_ids:
            locked[it["ticket_type_id"]] = locked.get(it["ticket_type_id"], 0) + it["quantity"]

    # ---------- 落库 ----------
    for o in orders:
        for k in [k for k in o if k.startswith("_")]:
            o.pop(k)
    ds.extend("order", orders)
    ds.extend("order_item", items)
    ds.extend("payment_record", payments)
    for t in tickets:
        for k in ("_ev_key", "_sess_id", "_cat", "_sess", "_rn_id"):
            t.pop(k, None)
        ds.add("ticket", t)
    ds.extend("verify_record", verify_rows)
    ds.extend("refund_apply", refund_rows)
    ds.extend("transfer_record", transfer_rows)

    for tt in ttypes:
        s = sold.get(tt["id"], 0)
        lk = locked.get(tt["id"], 0)
        if tt["status"] == "SOLD_OUT":
            tt["sold_stock"] = max(tt["total_stock"] - lk, 0)
            tt["locked_stock"] = lk
            tt["available_stock"] = tt["total_stock"] - tt["sold_stock"] - lk
            if tt["available_stock"] < 0:
                tt["available_stock"] = 0
                tt["total_stock"] = tt["sold_stock"] + lk
        else:
            tt["sold_stock"] = s
            tt["locked_stock"] = lk
            remain_ratio = 0.22 if tt["status"] in ("ON_SALE",) else 0.05
            need = max(int(s * remain_ratio), 60)
            tt["total_stock"] = s + lk + need
            tt["available_stock"] = need

    # 浏览量按订单量放大（详情页「xx 人看过」的观感）
    per_event_orders = {}
    for o in orders:
        per_event_orders[o["event_id"]] = per_event_orders.get(o["event_id"], 0) + 1
    for e in events:
        e["view_count"] = per_event_orders.get(e["id"], 0) * fk.rng.randint(6, 14)

    return {
        "orders": orders, "items": items, "tickets": tickets,
        "verify": verify_rows, "refund": refund_rows, "transfer": transfer_rows,
        "payments": payments, "sold": sold, "locked": locked,
        "coupon_orders": coupon_orders, "dedup_used": dedup_used,
        "today_sessions": today_sessions,
    }


# =====================================================================
# 7. 活动附属数据：活动 / 场次 / 票种 / 图集 / 轮播 / 公告 / CMS
# =====================================================================

DETAIL_HTML = """<h2>{title}</h2>
<p class="lead">{subtitle}</p>
<h3>展会亮点</h3>
<ul>
<li>同人志 / 谷子 / 手办 / 痛包四大专区，摊位 <b>{booths}</b> 家</li>
<li>主舞台每日 3 场，签售阵容 <b>40+</b> 位</li>
<li>COSER 自由行与官方摄影区全天开放</li>
</ul>
<h3>入场须知</h3>
<p>一人一票一证，入场须核验本人身份证件；儿童需由成人陪同并单独购票。</p>
<p>场馆内禁止携带大件行李、专业摄录设备（已备案媒体除外）。</p>
<h3>交通</h3>
<p>{city} · {venue}（{address}），{transit}。</p>"""

RULE_TIPS = ("本活动按天购票，请选择对应日期；跨天入场需分别购买当日票。"
             "门票一经售出，支持在活动开始前申请退款，需运营初审 + 财务复核。")

ANNOUNCEMENT = ("<p>【重要】本届展会启用<b>全实名核验</b>通道，请提前在「我的-实名认证」完成实名，"
                "现场凭电子票二维码 + 本人身份证件入场。</p>")


def build_event_assets(ds, fk, events, sessions, ttypes, anchor, now):
    ev_rows, ss_rows, tt_rows, img_rows = [], [], [], []
    seq_img = Seq(3007)

    for i, e in enumerate(events):
        booths = fk.rng.randint(60, 260)
        ev_rows.append({
            "id": e["id"], "title": e["title"], "subtitle": e["subtitle"],
            "cover_url": e["cover_url"], "event_type": e["event_type"],
            "start_time": e["start"], "end_time": e["end"],
            "city": e["city"], "venue": e["venue"],
            "address": e["address"],
            "longitude": e["lng"],
            "latitude": e["lat"],
            "area": e["area"],
            "detail_rich": DETAIL_HTML.format(title=e["title"], subtitle=e["subtitle"],
                                              booths=booths, city=e["city"], venue=e["venue"],
                                              address=e["address"], transit=e["transit"]),
            "rule_tips": RULE_TIPS,
            "announcement": ANNOUNCEMENT if i < 4 else None,
            "status": e["status"],
            "publish_time": e["publish_time"],
            "off_shelf_time": e["off_shelf_time"],
            "sort": e["sort"], "view_count": e["view_count"],
            "remark": "演示数据" if e["status"] in ("DRAFT", "PENDING_REVIEW") else None,
            "created_at": (e["publish_time"] or e["start"]) - timedelta(days=fk.rng.randint(3, 20)),
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 72)),
            "created_by": fk.rng.choice([1, 2, 3004]),
            "updated_by": fk.rng.choice([1, 2, 3004]),
            "version": 0, "deleted": 0,
        })

        # 详情图集：主展 9 张，其余 4~6 张
        n_img = 9 if e["key"] == "E1" else fk.rng.randint(4, 6)
        pool = list(DETAIL_IMAGES)
        fk.rng.shuffle(pool)
        for k in range(min(n_img, len(pool))):
            img_rows.append({
                "id": seq_img(), "event_id": e["id"], "image_url": pool[k], "sort": k + 1,
                "created_at": e["publish_time"] or e["start"],
                "updated_at": now - timedelta(hours=fk.rng.randint(1, 48)),
                "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
            })

    for s in sessions:
        ss_rows.append({
            "id": s["id"], "event_id": s["event_id"], "session_name": s["session_name"],
            "session_date": s["session_date"], "start_time": s["start_time"],
            "end_time": s["end_time"], "capacity": s["capacity"],
            "checkin_rule": s["checkin_rule"],
            "checkin_start_time": s["checkin_start_time"],
            "checkin_end_time": s["checkin_end_time"],
            "entry_limit_default": s["entry_limit_default"],
            "status": s["status"], "sort": s["sort"],
            "created_at": s["start_time"] - timedelta(days=10),
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 72)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })

    for t in ttypes:
        sess = next((s for s in sessions if s["id"] == t["session_id"]), None)
        tt_rows.append({
            "id": t["id"], "event_id": t["event_id"], "session_id": t["session_id"],
            "session_bind_type": t["session_bind_type"],
            "name": t["name"], "ticket_category": t["ticket_category"],
            "price": t["price"], "original_price": t["original_price"],
            "price_desc": t["price_desc"],
            "total_stock": t["total_stock"], "sold_stock": t["sold_stock"],
            "locked_stock": t["locked_stock"], "available_stock": t["available_stock"],
            "entry_limit": t["entry_limit"],
            "sale_start_time": t["sale_start_time"], "sale_end_time": t["sale_end_time"],
            "limit_per_order": t["limit_per_order"],
            "limit_per_idcard": t["limit_per_idcard"],
            "limit_per_user": t["limit_per_user"],
            "limit_scope": t["limit_scope"],
            "refund_rollback_stock": t["refund_rollback_stock"],
            "description": t["description"], "purchase_notice": t["purchase_notice"],
            "sort": t["sort"], "status": t["status"],
            "created_at": t["sale_start_time"] - timedelta(days=5),
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 48)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })

    ds.extend("event", ev_rows)
    ds.extend("event_session", ss_rows)
    ds.extend("ticket_type", tt_rows)
    ds.extend("event_image", img_rows)


def build_banner_notice_cms(ds, fk, events, anchor, now):
    seq_b, seq_n, seq_c = Seq(3006), Seq(3032), Seq(3037)
    on_sale = [e for e in events if e["status"] == "ON_SALE"]

    # 标题引用活动的真实 title（随档期滚动而变），不写死 ——
    # 否则「秋日漫游」会出现在冬天的活动轮播里。
    banners = [
        ("%s 开票" % on_sale[0]["title"], COVERS[0], "EVENT", str(on_sale[0]["id"]), on_sale[0]["id"], "ONLINE", 1),
        ("%s" % on_sale[1]["title"], COVERS[1], "EVENT", str(on_sale[1]["id"]), on_sale[1]["id"], "ONLINE", 2),
        ("%s · 预售" % on_sale[2]["title"], COVERS[2], "EVENT", str(on_sale[2]["id"]), on_sale[2]["id"], "ONLINE", 3),
        ("现场实名核验入场须知", COVERS[5], "PAGE", "/pages/event/message?eventId=%d" % on_sale[0]["id"], None, "ONLINE", 4),
        ("Coser 自由行报名通道", COVERS[3], "PAGE", "/pages/signup/index", None, "ONLINE", 5),
        ("往届回顾（已下线）", COVERS[4], "NONE", None, None, "OFFLINE", 6),
    ]
    rows = []
    for title, img, jt, jv, ev_id, st, sort in banners:
        rows.append({
            "id": seq_b(), "title": title, "image_url": img, "position": "HOME_TOP",
            "jump_type": jt, "jump_value": jv, "event_id": ev_id,
            "start_time": now - timedelta(days=fk.rng.randint(3, 30)),
            "end_time": now + timedelta(days=fk.rng.randint(10, 45)),
            "sort": sort, "status": st,
            "created_at": now - timedelta(days=fk.rng.randint(5, 35)),
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 96)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
    ds.extend("banner", rows)

    notices = [
        ("关于 %s南宁展会实名入场规则的说明" % cn_month(now.month), "SITE", "PUBLISHED", 1, 1),
        ("%s 开票公告" % on_sale[0]["title"], "EVENT", "PUBLISHED", 1, 2),
        ("%s 摊位招募启动" % on_sale[2]["title"], "EVENT", "PUBLISHED", 0, 3),
        ("退款审核时效调整通知", "SITE", "PUBLISHED", 0, 4),
        ("首页弹窗：%s特别场次预告" % on_sale[1]["title"], "HOME", "PUBLISHED", 1, 5),
        ("假期客服值班安排", "SITE", "OFFLINE", 0, 6),
        ("新番预热场 阵容待公布（草稿）", "EVENT", "DRAFT", 0, 7),
        ("会员权益升级预告（草稿）", "HOME", "DRAFT", 0, 8),
    ]
    rows = []
    for title, ntype, st, top, sort in notices:
        ev_id = None
        if ntype == "EVENT":
            ev_id = on_sale[min(sort - 1, len(on_sale) - 1)]["id"]
        rows.append({
            "id": seq_n(), "title": title, "notice_type": ntype,
            "content": "<p>%s</p><p>详情请以活动详情页公告为准，如有疑问请联系在线客服。</p>" % title,
            "event_id": ev_id,
            "start_time": now - timedelta(days=fk.rng.randint(1, 20)),
            "end_time": now + timedelta(days=fk.rng.randint(15, 60)),
            "is_top": top, "sort": sort, "status": st,
            "publish_time": (now - timedelta(days=fk.rng.randint(1, 20))) if st != "DRAFT" else None,
            "publisher_id": 2 if st != "DRAFT" else None,
            "remark": None,
            "created_at": now - timedelta(days=fk.rng.randint(2, 25)),
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 72)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
    ds.extend("notice", rows)

    cms = [
        ("agreement.user", "用户服务协议", "AGREEMENT", "JSON", "1.2",
         '{"version":"1.2","title":"用户服务协议","sections":[{"h":"一、服务内容","p":"本平台为漫展主办方提供电子票务与现场核验服务。"},{"h":"二、实名要求","p":"购票与入场均需完成实名认证，一人一票一证。"}]}'),
        ("agreement.privacy", "隐私政策", "AGREEMENT", "JSON", "1.1",
         '{"version":"1.1","title":"隐私政策","sections":[{"h":"一、收集范围","p":"手机号、姓名、证件号码，仅用于实名核验与入场验票。"},{"h":"二、存储方式","p":"证件信息加密存储，页面仅展示脱敏结果。"}]}'),
        ("agreement.refund", "退票规则", "AGREEMENT", "RICH_TEXT", "1.0",
         "<p>活动开始前可申请退款，需经运营初审与财务复核两级审批；活动开始后不支持退款。</p>"),
        ("service.wechatCsrUrl", "客服微信二维码", "CUSTOMER_SERVICE", "TEXT", None,
         "/api/public/file/202610/67624dd99ff44f9387d6b548fb8ef8ea.png"),
        ("service.servicePhone", "客服电话", "CUSTOMER_SERVICE", "TEXT", None, "400-820-2026"),
        ("service.serviceHours", "客服服务时间", "CUSTOMER_SERVICE", "TEXT", None, "每日 09:00–21:00"),
        ("page.homeNotice", "首页公告条", "PAGE", "JSON", None,
         '{"items":["本届南宁展会全实名核验，请提前完成实名认证","%s预售已开启，早鸟票限量"]}' % on_sale[2]["title"]),
        ("page.aboutUs", "关于我们", "PAGE", "RICH_TEXT", None,
         "<p>漫展票务由南宁本地主办方联合运营，提供电子票、通行证与现场核验一体化服务。</p>"),
        ("page.faq", "常见问题", "PAGE", "JSON", None,
         '{"items":[{"q":"门票可以转让吗？","a":"支持官方转让，入口在票券详情页。"},{"q":"可以退票吗？","a":"活动开始前可申请，需两级审核。"}]}'),
        ("announcement.global", "全站公告", "ANNOUNCEMENT", "TEXT", None,
         "本届展会全实名核验，请提前完成实名认证。"),
        ("pay.demoNotForProduction", "支付演示开关", "PAY", "JSON", None,
         '{"demo":true,"note":"local/demo 档位使用 stub 支付，回调验签恒真，勿用于生产"}'),
        ("page.springFestivalPreview", "春节档期预告（未启用）", "PAGE", "RICH_TEXT", None,
         "<p>春节档期预告内容待定。</p>"),
    ]
    rows = []
    for key, name, group, ctype, ver, content in cms:
        rows.append({
            "id": seq_c(), "config_key": key, "config_name": name,
            "config_group": group, "content": content, "content_type": ctype,
            "version_no": ver,
            "effective_time": now - timedelta(days=30) if group == "AGREEMENT" else None,
            "status": "DISABLED" if key == "page.springFestivalPreview" else "ENABLED",
            "remark": None,
            "created_at": now - timedelta(days=60),
            "updated_at": now - timedelta(days=fk.rng.randint(1, 20)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
    ds.extend("cms_config", rows)


def build_carts(ds, fk, users, ttypes, anchor, now):
    cart_seq, ci_seq = Seq(3010), Seq(3011)
    candidates = [u for u in users if u["status"] == "NORMAL"]
    picked = fk.rng.sample(candidates, min(420, len(candidates)))
    on_sale = [t for t in ttypes if t["status"] == "ON_SALE"]
    rows, item_rows = [], []
    for u in picked:
        tt = fk.rng.choice(on_sale)
        cid = cart_seq()
        qty1 = fk.rng.randint(1, 3)
        invalid = fk.rng.random() < 0.18
        rows.append({
            "id": cid, "user_id": u["id"], "event_id": tt["event_id"],
            "item_count": 1 + (1 if fk.rng.random() < 0.35 else 0),
            "total_quantity": qty1, "selected_quantity": 0 if invalid else qty1,
            "created_at": now - timedelta(hours=fk.rng.randint(1, 240)),
            "updated_at": now - timedelta(minutes=fk.rng.randint(1, 600)),
            "created_by": u["id"], "updated_by": u["id"], "version": 0, "deleted": 0,
        })
        item_rows.append({
            "id": ci_seq(), "cart_id": cid, "user_id": u["id"], "event_id": tt["event_id"],
            "session_id": tt["session_id"], "ticket_type_id": tt["id"], "quantity": qty1,
            "selected": 0 if invalid else 1, "price_snapshot": tt["price"],
            "status": "INVALID" if invalid else "VALID",
            "invalid_reason": "该票种已停售" if invalid else None,
            "created_at": now - timedelta(hours=fk.rng.randint(1, 240)),
            "updated_at": now - timedelta(minutes=fk.rng.randint(1, 600)),
            "created_by": u["id"], "updated_by": u["id"], "version": 0, "deleted": 0,
        })
    ds.extend("cart", rows)
    ds.extend("cart_item", item_rows)


# =====================================================================
# 8. 报名 / 志愿者 / 通行证
# =====================================================================


def build_signup_volunteer_pass(ds, fk, users, rels_by_user, all_rel, events, anchor, now):
    si_seq, sr_seq, sm_seq, sc_seq = Seq(3021), Seq(3022), Seq(3023), Seq(3024)
    vp_seq, va_seq = Seq(3027), Seq(3028)
    pa_seq, ps_seq = Seq(3018), Seq(3019)

    ev_by_key = {e["key"]: e for e in events}
    verified_users = [u for u in users if u["realname_verified"] == 1 and u["status"] == "NORMAL"]
    rel_by_user = rels_by_user

    # ---------- 报名项目 ----------
    # 报名窗口同样用「相对锚点的天数偏移」。
    # 安全区约束（见 DEMO-DATASET.md §7）：SIGNING 项目的截止时间必须 ≥ 今天+3 天，
    # 否则 signup-item-close 定时任务会把它们关掉，示例数据当场变形。
    plan = [
        ("E1", "现场志愿者招募", "VOLUNTEER", "STAFF", "SIGNING", 80, 1, 1, 1, -20, 4),
        ("E1", "COSER 自由行招募", "NORMAL", "COSER_FREE", "SIGNING", 200, 1, 0, 1, -20, 4),
        ("E1", "官方摄影师招募", "NORMAL", "OFFICIAL_PHOTOGRAPHER", "SIGNING", 40, 1, 1, 1, -20, 3),
        ("E1", "同人摊主展位报名", "NORMAL", None, "CLOSED", 120, 1, 1, 0, -22, -12),
        ("E2", "夜场 COSER 报名", "NORMAL", "COSER_FREE", "SIGNING", 150, 1, 0, 1, -8, 6),
        ("E3", "国风志愿者招募", "VOLUNTEER", "STAFF", "SIGNING", 60, 1, 1, 1, -2, 16),
        ("E3", "国风社团展位报名", "NORMAL", None, "NOT_STARTED", 80, 1, 1, 0, 4, 18),
        ("E5", "往届志愿者（存档）", "VOLUNTEER", None, "FINISHED", 50, 1, 1, 1, -30, -19),
        ("E7", "南宁快闪市集摊主报名", "NORMAL", None, "FINISHED", 60, 0, 1, 0, -22, -11),
        ("E8", "新番志愿者预招募（草稿）", "VOLUNTEER", "STAFF", "DRAFT", 40, 1, 1, 1, 24, 28),
    ]
    items = []
    for idx, (ek, name, cat, grant, st, quota, req_rn, req_mat, chk, s, e) in enumerate(plan):
        ev = ev_by_key[ek]
        items.append({
            "id": si_seq(), "event_id": ev["id"], "name": name, "category": cat,
            "grant_pass_type": grant,
            "cover_url": COVERS[(idx + 2) % len(COVERS)],
            "description": "%s · %s" % (ev["title"], name),
            # ⚠️ 与管理端 FormSchemaEditor.serialize() 同一约定：
            # 数组 + field/type + options:[{label,value}]。
            # 不要再写 {"fields":[...]} 包裹 + key 键名 + 字符串 options——
            # C 端 parseFormSchema 只认数组，包裹形状会被按空表单下发，
            # 小程序报名弹窗就渲染不出任何输入框。
            # ⚠️ require_realname / require_material 是「领域层强制 + 表单控件」两件事：
            # 后端 SignupSubmitService 在 requireRealname 时强制要 realnameId、
            # requireMaterial 时强制要 materials ≥1（否则一律 40711「请完整填写报名信息」），
            # 而 C 端只按 formSchema 渲染控件 —— schema 里没有 realnameId / image 字段，
            # 用户就**无处可填**，弹窗看着填满了照样提交失败。
            # 故这两个保留字段必须与开关同步下发（契约 API-C-023 示例即如此）。
            "form_schema": json.dumps(
                ([{"field": "realnameId", "label": "实名信息", "type": "select",
                   "required": True}] if req_rn else [])
                + [
                    {"field": "nickname", "label": "常用昵称", "type": "text",
                     "required": True},
                    {"field": "experience", "label": "相关经历", "type": "textarea",
                     "required": False},
                    {"field": "size", "label": "服装尺码", "type": "select",
                     "options": [{"label": v, "value": v} for v in ("S", "M", "L", "XL")],
                     "required": chk == 1},
                ]
                + ([{"field": "materials", "label": "资质材料", "type": "image",
                     "required": True, "maxCount": 5}] if req_mat else []),
                ensure_ascii=False),
            "require_realname": req_rn, "require_material": req_mat,
            "material_desc": "请上传近半年作品或任职证明" if req_mat else None,
            "quota": quota, "approved_count": 0,
            "signup_start_time": at(anchor, s, 10),
            "signup_end_time": at(anchor, e, 22),
            "checkin_enabled": chk, "status": st, "sort": idx + 1,
            "created_at": at(anchor, s, 9),
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 48)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
            "_ev": ev,
        })

    # 老志愿者池：让同一批人在多个志愿者项目里都通过并到岗，
    # 出勤累计自然达到 3 次（等级由 attendance_count 派生，不落列）
    veterans = {u["id"] for u in fk.rng.sample(verified_users, min(40, len(verified_users)))}

    # ---------- 报名记录 ----------
    records, materials, checkins = [], [], []
    volunteer_att, profile_map = [], {}
    admin_names = {1: "超级管理员", 2: "运营", 3004: "审核员01"}

    for it in items:
        st = it["status"]
        if st in ("DRAFT", "NOT_STARTED"):
            n = fk.rng.randint(0, 6)
        elif st == "SIGNING":
            n = fk.rng.randint(40, 110) if it["category"] == "VOLUNTEER" else fk.rng.randint(60, 160)
        else:
            n = fk.rng.randint(40, 90)

        pool = verified_users if it["require_realname"] else [u for u in users if u["status"] == "NORMAL"]
        cands = fk.rng.sample(pool, min(n, len(pool)))
        if it["category"] == "VOLUNTEER":
            have = {u["id"] for u in cands}
            cands = cands + [next(u for u in verified_users if u["id"] == vid)
                             for vid in veterans if vid not in have][:20]
        for u in cands:
            rels = [r for r in (rel_by_user.get(u["id"]) or []) if r["verify_status"] == "VERIFIED"]
            if it["require_realname"] and not rels:
                continue
            rel = rels[0] if rels else None
            if st == "SIGNING":
                s_status = fk.weighted([("PENDING", .52), ("APPROVED", .32),
                                        ("RETURNED", .09), ("REJECTED", .07)])
            elif st in ("FINISHED", "CLOSED"):
                s_status = fk.weighted([("APPROVED", .70), ("RETURNED", .12),
                                        ("REJECTED", .18)])
            else:
                s_status = "PENDING"
            if (u["id"] in veterans and it["category"] == "VOLUNTEER"
                    and st in ("SIGNING", "FINISHED", "CLOSED")):
                s_status = "APPROVED"   # 老志愿者：跨届连续通过，出勤累计 ≥3
            created = it["signup_start_time"] + timedelta(
                hours=fk.rng.randint(1, max(2, int((min(now, it["signup_end_time"]) - it["signup_start_time"]).total_seconds() // 3600))))
            if created > now:
                created = now - timedelta(hours=fk.rng.randint(1, 100))

            rid = sr_seq()
            audit_time = created + timedelta(hours=fk.rng.randint(2, 72)) if s_status != "PENDING" else None
            if audit_time and audit_time > now:
                audit_time = now - timedelta(hours=1)
            checked_in = 0
            checkin_time = None
            checkin_type = None
            if s_status == "APPROVED" and it["checkin_enabled"] and st in ("FINISHED", "SIGNING"):
                force = (u["id"] in veterans)
                if force or fk.rng.random() < (0.78 if st == "FINISHED" else 0.55):
                    checked_in = 1
                    checkin_time = (it["_ev"]["start"] + timedelta(minutes=fk.rng.randint(-40, 120)))
                    if checkin_time > now:
                        checkin_time = now - timedelta(minutes=fk.rng.randint(5, 60))
                    checkin_type = fk.weighted([("SELF", .72), ("ADMIN", .28)])

            records.append({
                "id": rid,
                "signup_no": "SG" + created.strftime("%Y%m%d") + "%08d" % sr_seq.n,
                "signup_item_id": it["id"], "event_id": it["event_id"], "user_id": u["id"],
                "realname_id": rel["id"] if rel else None,
                "realname_mask": rel["real_name_mask"] if rel else None,
                "form_data": json.dumps({
                    "nickname": u["nickname"],
                    "experience": fk.rng.choice([None, "参加过 2 届同人展", "有 3 年 cos 经验", "摄影社团成员"]),
                    "size": fk.rng.choice(["S", "M", "L", "XL"]),
                }, ensure_ascii=False),
                "status": s_status,
                "auditor_id": 2 if s_status != "PENDING" else None,
                "auditor_name": admin_names[2] if s_status != "PENDING" else None,
                "audit_time": audit_time,
                "audit_opinion": (None if s_status == "PENDING" else
                                  ("资料齐全，通过" if s_status == "APPROVED" else
                                   ("作品集不完整，请补充后再提交" if s_status == "RETURNED" else
                                    "不符合本次招募要求"))),
                "return_count": 1 if s_status == "RETURNED" else 0,
                "checked_in": checked_in, "checkin_time": checkin_time,
                "checkin_admin_id": 3 if checkin_type == "ADMIN" else None,
                "checkin_type": checkin_type,
                "notify_status": fk.weighted([("SENT", .82), ("NOT_SENT", .12), ("FAILED", .06)]),
                "created_at": created, "updated_at": checkin_time or audit_time or created,
                "created_by": u["id"], "updated_by": 2 if s_status != "PENDING" else u["id"],
                "version": 0, "deleted": 0,
            })

            if it["require_material"] and fk.rng.random() < 0.7:
                for m in range(fk.rng.randint(1, 2)):
                    materials.append({
                        "id": sm_seq(), "signup_record_id": rid, "user_id": u["id"],
                        "material_type": fk.rng.choice(["PORTFOLIO", "WORK_PROOF", "PHOTO"]),
                        "material_name": fk.rng.choice(["作品集.pdf", "任职证明.jpg", "个人作品 3 张.zip"]),
                        "file_url": DETAIL_IMAGES[fk.rng.randrange(len(DETAIL_IMAGES))],
                        "file_name": "material-%d.jpg" % sm_seq.n,
                        "file_size": fk.rng.randint(120_000, 4_000_000),
                        "file_type": "IMAGE", "sort": m + 1,
                        "created_at": created, "updated_at": created,
                        "created_by": u["id"], "updated_by": u["id"], "version": 0, "deleted": 0,
                    })

            if checked_in:
                checkins.append({
                    "id": sc_seq(), "signup_record_id": rid, "signup_item_id": it["id"],
                    "event_id": it["event_id"], "session_id": None, "user_id": u["id"],
                    "checkin_type": checkin_type, "checkin_code": None,
                    "checkin_time": checkin_time,
                    "checkin_admin_id": 3 if checkin_type == "ADMIN" else None,
                    "checkin_remark": "现场到岗确认" if checkin_type == "ADMIN" else None,
                    "created_at": checkin_time,
                })

            # 志愿者档案 + 出勤
            if it["category"] == "VOLUNTEER" and s_status == "APPROVED" and rel:
                p = profile_map.get(u["id"])
                if p is None:
                    p = {
                        "id": vp_seq(), "user_id": u["id"], "realname_id": rel["id"],
                        "realname_mask": rel["real_name_mask"], "attendance_count": 0,
                        "violation_count": 0, "exclusive_qualified": 0, "status": "ACTIVE",
                        "blacklist_reason": None, "blacklisted_at": None,
                        "first_attendance_time": None, "last_attendance_time": None,
                        "remark": None,
                        "created_at": audit_time or created, "updated_at": now,
                        "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
                    }
                    profile_map[u["id"]] = p
                    ds.add("volunteer_profile", p)
                if checked_in:
                    p["attendance_count"] += 1
                    p["first_attendance_time"] = p["first_attendance_time"] or checkin_time
                    p["last_attendance_time"] = checkin_time
                    volunteer_att.append({
                        "id": va_seq(), "signup_record_id": rid, "user_id": u["id"],
                        "event_id": it["event_id"], "signup_item_id": it["id"],
                        "attended_at": checkin_time,
                        "source": "CHECKIN_SELF" if checkin_type == "SELF" else "CHECKIN_MANUAL",
                        "created_at": checkin_time,
                        "created_by": u["id"] if checkin_type == "SELF" else 3,
                    })

    # 老志愿者：出勤次数由流水自然累计（上面让同一批人在多个项目里到岗）
    for p in profile_map.values():
        p["exclusive_qualified"] = 1 if (p["attendance_count"] >= 3 and p["status"] == "ACTIVE"
                                         and p["violation_count"] == 0) else 0
        p["exclusive_qualified"] = 1 if p["attendance_count"] >= 3 else 0
    # 违规与拉黑样本
    violators = fk.rng.sample(list(profile_map.values()), min(6, len(profile_map)))
    for p in violators:
        p["violation_count"] = fk.rng.randint(1, 2)
        p["exclusive_qualified"] = 0
    if violators:
        bl = violators[0]
        bl["status"] = "BLACKLISTED"
        bl["blacklist_reason"] = "连续两届报名后无故缺席，且未提前告知"
        bl["blacklisted_at"] = now - timedelta(days=fk.rng.randint(5, 40))
        bl["exclusive_qualified"] = 0

    # 项目已通过人数回填
    approved_cnt = {}
    for r in records:
        if r["status"] == "APPROVED":
            approved_cnt[r["signup_item_id"]] = approved_cnt.get(r["signup_item_id"], 0) + 1
    for it in items:
        it["approved_count"] = approved_cnt.get(it["id"], 0)

    # ---------- 通行证 ----------
    pass_apply_rows, pass_rows = [], []
    pass_events = [e for e in events if e["key"] in ("E1", "E2", "E3", "E4", "E5", "E6")]
    phys_seq = 1

    # (a) C 端申证：三类型 × 四审核态
    pa_plan = [("COSER_FREE", 90), ("OFFICIAL_PHOTOGRAPHER", 50), ("VOLUNTEER", 60)]
    for ptype, cnt in pa_plan:
        for _ in range(cnt):
            u = fk.rng.choice(verified_users)
            rels = [r for r in (rel_by_user.get(u["id"]) or []) if r["verify_status"] == "VERIFIED"]
            if not rels:
                continue
            rel = rels[0]
            ev = fk.rng.choice(pass_events)
            st = fk.weighted([("APPROVED", .55), ("PENDING", .25), ("RETURNED", .10), ("REJECTED", .10)])
            created = now - timedelta(days=fk.rng.randint(1, 40), hours=fk.rng.randint(0, 23))
            if created < ev["start"] - timedelta(days=45):
                created = ev["start"] - timedelta(days=fk.rng.randint(10, 40))
            audit_time = created + timedelta(hours=fk.rng.randint(2, 72)) if st in ("APPROVED", "RETURNED", "REJECTED") else None
            if audit_time and audit_time > now:
                audit_time = None
                st = "PENDING"
            paid = pa_seq()
            rec = {
                "id": paid,
                "apply_no": "PA" + created.strftime("%Y%m%d") + "%08d" % pa_seq.n,
                "user_id": u["id"], "pass_type": ptype, "event_id": ev["id"],
                "realname_id": rel["id"], "realname_mask": rel["real_name_mask"],
                "form_data": json.dumps({
                    "cn": u["nickname"], "works": fk.rng.choice(["个人 cos 作品 12 组", "同人插画 30 张", "展会摄影 200+ 张"]),
                    "social": "@%s" % u["nickname"][:6],
                }, ensure_ascii=False),
                "contact_phone_mask": u["phone_mask"],
                "org_name": fk.rng.choice([None, "自由 coser", "星海摄影社", "同人社团「纸月」", "XX 大学动漫社"]),
                "audit_status": st,
                "auditor_id": 2 if audit_time else None,
                "auditor_name": admin_names[2] if audit_time else None,
                "audit_time": audit_time,
                "audit_opinion": (None if not audit_time else
                                  ("资质符合，已发放通行证" if st == "APPROVED" else
                                   ("作品链接失效，请重新提交" if st == "RETURNED" else
                                    "未达到本届 COSER 审核标准"))),
                "return_count": 1 if st == "RETURNED" else 0,
                "pass_id": None,
                "created_at": created, "updated_at": audit_time or created,
                "created_by": u["id"], "updated_by": 2 if audit_time else u["id"],
                "version": 0, "deleted": 0,
            }
            pass_apply_rows.append(rec)

            if st == "APPROVED":
                pid = ps_seq()
                pno = "P" + created.strftime("%Y%m%d") + "%08d" % ps_seq.n
                ended = ev["end"] < now
                pstatus = "EXPIRED" if ended else ("VOIDED" if fk.rng.random() < 0.04 else "UNUSED")
                vs = ev["start"] - timedelta(days=1)
                ve = ev["end"] + timedelta(hours=2)
                pass_rows.append({
                    "id": pid, "pass_no": pno, "user_id": u["id"], "type": ptype,
                    "event_id": ev["id"], "pass_apply_id": paid, "source": "APPLY",
                    "source_signup_record_id": None,
                    "realname_id": rel["id"], "realname_mask": rel["real_name_mask"],
                    "org_name": rec["org_name"],
                    "physical_pass_no": None,
                    "valid_start": vs, "valid_end": ve,
                    "verify_count": 0, "first_verify_time": None, "last_verify_time": None,
                    "last_verify_admin_id": None,
                    "qr_token": qr_token(1, pno, "PASS", int(ve.timestamp())),
                    "qr_version": 1, "status": pstatus,
                    "revoke_reason": "主办方核查发现资质造假，吊销证件" if pstatus == "VOIDED" else None,
                    "remark": None,
                    "created_at": audit_time, "updated_at": now - timedelta(hours=fk.rng.randint(1, 72)),
                    "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
                })
                rec["pass_id"] = pid

    # (b) 主办方直发：五类实体证
    direct_plan = [("STAFF", 55), ("EXHIBITOR", 45), ("PARTNER", 20), ("GUEST", 20), ("PRESS", 20)]
    for ptype, cnt in direct_plan:
        for _ in range(cnt):
            u = fk.rng.choice(verified_users)
            rels = [r for r in (rel_by_user.get(u["id"]) or []) if r["verify_status"] == "VERIFIED"]
            if not rels:
                continue
            rel = rels[0]
            ev = fk.rng.choice(pass_events)
            pid = ps_seq()
            pno = "P" + ev["start"].strftime("%Y%m%d") + "%08d" % ps_seq.n
            ended = ev["end"] < now
            pstatus = "EXPIRED" if ended else ("VOIDED" if fk.rng.random() < 0.03 else "UNUSED")
            vs = ev["start"] - timedelta(days=1)
            ve = ev["end"] + timedelta(hours=2)
            pass_rows.append({
                "id": pid, "pass_no": pno, "user_id": u["id"], "type": ptype,
                "event_id": ev["id"], "pass_apply_id": None, "source": "ADMIN",
                "source_signup_record_id": None,
                "realname_id": rel["id"], "realname_mask": rel["real_name_mask"],
                "org_name": fk.rng.choice([None, "主办方", "参展商「月见屋」", "合作媒体 ACG 前线"]),
                "physical_pass_no": "PHY%d%05d" % (ev["start"].year, phys_seq),
                "valid_start": vs, "valid_end": ve,
                "verify_count": fk.rng.randint(0, 3) if not ended else fk.rng.randint(1, 3),
                "first_verify_time": None, "last_verify_time": None,
                "last_verify_admin_id": None,
                "qr_token": qr_token(1, pno, "PASS", int(ve.timestamp())),
                "qr_version": 1, "status": pstatus,
                "revoke_reason": "未按约定到岗，证件作废" if pstatus == "VOIDED" else None,
                "remark": "实体证，现场凭原件核验",
                "created_at": ev["start"] - timedelta(days=fk.rng.randint(3, 20)),
                "updated_at": now - timedelta(hours=fk.rng.randint(1, 72)),
                "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
            })
            phys_seq += 1

    # (c) 报名联动发证：审核通过 / 签到成功触发（幂等键 = source_signup_record_id）
    grant_items = {it["id"]: it for it in items if it["grant_pass_type"]}
    linked = [r for r in records if r["status"] == "APPROVED" and r["signup_item_id"] in grant_items]
    fk.rng.shuffle(linked)
    for r in linked[:40]:
        it = grant_items[r["signup_item_id"]]
        ev = it["_ev"]
        pid = ps_seq()
        pno = "P" + ev["start"].strftime("%Y%m%d") + "%08d" % ps_seq.n
        ended = ev["end"] < now
        vs = ev["start"] - timedelta(days=1)
        ve = ev["end"] + timedelta(hours=2)
        pass_rows.append({
            "id": pid, "pass_no": pno, "user_id": r["user_id"], "type": it["grant_pass_type"],
            "event_id": ev["id"], "pass_apply_id": None, "source": "SIGNUP",
            "source_signup_record_id": r["id"],
            "realname_id": r["realname_id"], "realname_mask": r["realname_mask"],
            "org_name": None, "physical_pass_no": None,
            "valid_start": vs, "valid_end": ve,
            "verify_count": 0, "first_verify_time": None, "last_verify_time": None,
            "last_verify_admin_id": None,
            "qr_token": qr_token(1, pno, "PASS", int(ve.timestamp())),
            "qr_version": 1, "status": "EXPIRED" if ended else "UNUSED",
            "revoke_reason": None,
            "remark": "报名审核通过自动发放",
            "created_at": r["audit_time"] or r["created_at"],
            "updated_at": now - timedelta(hours=fk.rng.randint(1, 48)),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })

    # 通行证核验次数回填（仅累加 verify_count，不改状态 —— BR-PASS-008）
    for p in pass_rows:
        vc = p["verify_count"]
        if vc:
            p["first_verify_time"] = p["valid_start"] + timedelta(hours=fk.rng.randint(1, 8))
            p["last_verify_time"] = p["first_verify_time"] + timedelta(hours=vc)
            p["last_verify_admin_id"] = 3

    ds.extend("signup_item", [{k: v for k, v in it.items() if not k.startswith("_")} for it in items])
    ds.extend("signup_record", records)
    ds.extend("signup_material", materials)
    ds.extend("signup_checkin", checkins)
    ds.extend("volunteer_attendance", volunteer_att)
    ds.extend("pass_apply", pass_apply_rows)
    ds.extend("pass", pass_rows)

    return {"items": items, "records": records, "pass_apply": pass_apply_rows, "pass": pass_rows}


# =====================================================================
# 9. 留言 / 举报
# =====================================================================

MSG_BODY = [
    "第一天人有点多，建议早点去排队，九点前到基本不用等。",
    "签售区排队动线设计得不错，比上一届好太多了。",
    "想问下 VIP 票的多次入场是可以随便进出吗？",
    "场馆空调有点冷，穿薄外套来的朋友记得加件衣服。",
    "同人区这次的摊位质量很高，买到心仪的本子了！",
    "停车场今天满了，建议坐地铁过来。",
    "官方摄影区的灯光比去年柔和，出片率提升明显。",
    "能不能增加寄存柜？大件行李真的不方便。",
    "现场核验很快，扫码加身份证核对，十秒就进去了。",
    "今年的周边袋设计好看，可惜去晚了没抢到。",
    "舞台音响有点炸，靠前排耳朵受不了。",
    "求问第二天还有没有 coser 巡游？",
    "带了小朋友来，儿童票核验也挺顺的。",
    "餐饮区价格偏高，建议自带水。",
    "整体体验不错，希望明年场地再大一点。",
    "志愿者很热情，问路都耐心指路，点赞。",
    "从邕江那边过来确实方便，地铁口出来走几步就到。",
    "南宁的秋天还是有点热，建议穿薄一点。",
]

MSG_RISK = [
    "出几张票，加我微信私聊，价格好商量",
    "有偿代购，需要的私信我，内部渠道",
    "低价收票，微信交易秒到账",
    "这个主办方就是骗子，大家别买",
]


def build_messages(ds, fk, users, events, anchor, now, sensitive_words):
    seq_m, seq_r = Seq(3025), Seq(3026)
    ev_weights = [max(e["view_count"], 1) for e in events]
    normal_users = [u for u in users if u["status"] == "NORMAL"]
    words = [w for w, _ in sensitive_words] or ["代购", "微信交易", "骗子"]

    rows = []
    top_used = set()
    for _ in range(COUNTS["msg"]):
        ev = fk.rng.choices(events, weights=ev_weights, k=1)[0]
        u = fk.rng.choice(normal_users)
        created = now - timedelta(days=fk.rng.randint(0, 50), hours=fk.rng.randint(0, 23),
                                  minutes=fk.rng.randint(0, 59))
        if created < anchor.replace(day=1):
            created = anchor - timedelta(days=fk.rng.randint(0, 20))
        risk = fk.rng.random() < 0.13
        if risk:
            content = fk.rng.choice(MSG_RISK)
            hit = [w for w in words if w in content]
            if not hit:
                hit = [words[0]] if words else []
                content = content + "（" + (hit[0] if hit else "") + "）"
            intercept = fk.weighted([("REJECT", .34), ("REVIEW", .40), ("REPLACE", .26)])
            status = fk.weighted([("PENDING", .55), ("HIDDEN", .30), ("DELETED", .15)])
        else:
            content = fk.rng.choice(MSG_BODY)
            hit, intercept = [], "NONE"
            status = fk.weighted([("VISIBLE", .78), ("PENDING", .17), ("HIDDEN", .05)])
        is_top = 0
        if not risk and status == "VISIBLE" and ev["id"] not in top_used and fk.rng.random() < 0.35:
            is_top = 1
            top_used.add(ev["id"])
        replied = status == "VISIBLE" and fk.rng.random() < 0.25
        rows.append({
            "id": seq_m(), "event_id": ev["id"], "user_id": u["id"],
            "content": content[:1000], "images": None,
            "hit_sensitive": 1 if hit else 0,
            "sensitive_words": ",".join(hit) if hit else None,
            "intercept_type": intercept, "status": status,
            "auditor_id": 2 if status in ("VISIBLE", "HIDDEN", "DELETED") else None,
            "audit_time": (created + timedelta(hours=fk.rng.randint(1, 48))) if status in ("VISIBLE", "HIDDEN", "DELETED") else None,
            "audit_opinion": (None if status == "VISIBLE" else
                              ("命中拦截词，转人工审核后隐藏" if status == "HIDDEN" else "违规内容，已删除")),
            "report_count": 0,
            "like_count": 0,
            "is_top": is_top,
            "reply_content": ("感谢反馈，已记录并同步给现场运营。" if replied else None),
            "reply_admin_id": 2 if replied else None,
            "reply_time": (created + timedelta(hours=fk.rng.randint(2, 24))) if replied else None,
            "publish_ip": "10.%d.%d.%d" % (fk.rng.randint(0, 200), fk.rng.randint(0, 255), fk.rng.randint(1, 254)),
            "created_at": created, "updated_at": created,
            "created_by": u["id"], "updated_by": u["id"], "version": 0, "deleted": 0,
        })

    # 保证四态齐全（小规模下 DELETED/HIDDEN 可能随机取不到，管理端筛选项会空）
    seen = {m["status"] for m in rows}
    for need in ("VISIBLE", "PENDING", "HIDDEN", "DELETED"):
        if need in seen:
            continue
        cand = next((m for m in rows if m["status"] == "VISIBLE"), None) or rows[0]
        cand["status"] = need
        cand["is_top"] = 0
        if need in ("HIDDEN", "DELETED"):
            cand["auditor_id"] = 2
            cand["audit_time"] = cand["created_at"] + timedelta(hours=fk.rng.randint(1, 24))
            cand["audit_opinion"] = "命中拦截词，转人工审核后隐藏" if need == "HIDDEN" else "违规内容，已删除"
        seen.add(need)

    # 举报：只为命中拦截词 / 已隐藏的留言生成，保持语义闭环
    risky = [m for m in rows if m["hit_sensitive"] == 1 or m["status"] in ("HIDDEN", "DELETED")]
    report_rows = []
    seen = set()
    for m in risky[:120]:
        if fk.rng.random() > 0.55:
            continue
        reporter = fk.rng.choice(normal_users)
        key = (m["id"], reporter["id"])
        if key in seen:
            continue
        seen.add(key)
        st = fk.weighted([("PENDING", .45), ("ACCEPTED", .35), ("IGNORED", .20)])
        created = m["created_at"] + timedelta(hours=fk.rng.randint(1, 72))
        if created > now:
            created = now - timedelta(hours=fk.rng.randint(1, 24))
        report_rows.append({
            "id": seq_r(), "message_id": m["id"], "event_id": m["event_id"],
            "reporter_user_id": reporter["id"],
            "reason_type": fk.weighted([("TRADE", .50), ("AD", .20), ("ABUSE", .15),
                                        ("FRAUD", .10), ("OTHER", .05)]),
            "reason": fk.rng.choice(["留言里留了微信号，明显是卖票的", "反复刷广告",
                                     "辱骂其他观众", "疑似诈骗，要求私下转账"]),
            "images": None, "status": st,
            "handler_id": 2 if st != "PENDING" else None,
            "handler_name": "运营" if st != "PENDING" else None,
            "handle_time": (created + timedelta(hours=fk.rng.randint(1, 36))) if st != "PENDING" else None,
            "handle_opinion": ("确认违规，留言已隐藏" if st == "ACCEPTED" else
                               ("举报不成立，内容正常" if st == "IGNORED" else None)),
            "created_at": created, "updated_at": created,
            "created_by": reporter["id"], "updated_by": reporter["id"], "version": 0, "deleted": 0,
        })
        m["report_count"] = m.get("report_count", 0) + 1

    ds.extend("message", rows)
    ds.extend("message_report", report_rows)


# =====================================================================
# 10. 营销：优惠券 / 兑换码
# =====================================================================


def build_marketing(ds, fk, users, coupon_orders, events, anchor, now):
    c_seq, g_seq, rc_seq = Seq(3029), Seq(3030), Seq(3031)
    on_sale = [e for e in events if e["status"] == "ON_SALE"]

    coupons = [
        ("开业满 200 减 30", "FULL_REDUCTION", 3000, None, 20000, None, 5000, "ALL", None),
        ("满 500 减 80", "FULL_REDUCTION", 8000, None, 50000, None, 2000, "EVENT", str(on_sale[0]["id"])),
        ("全站 9 折券", "DISCOUNT", None, 90, 0, 5000, 3000, "ALL", None),
        ("无门槛 15 元现金券", "CASH", 1500, None, 0, None, 8000, "ALL", None),
        ("%s专享 85 折" % on_sale[2]["title"], "DISCOUNT", None, 85, 10000, 8000, 1500, "EVENT", str(on_sale[2]["id"])),
        ("已过期 · 假期档早鸟券", "CASH", 1000, None, 0, None, 1000, "ALL", None),
    ]
    c_rows = []
    for name, ctype, amount, rate, min_amt, max_disc, total, scope, scope_ids in coupons:
        c_rows.append({
            "id": c_seq(), "coupon_name": name, "coupon_type": ctype,
            "discount_amount": amount, "discount_rate": rate, "min_amount": min_amt,
            "max_discount": max_disc, "total_count": total,
            "issued_count": 0, "used_count": 0, "per_limit": 1,
            "scope_type": scope, "scope_ids": scope_ids,
            "valid_start_time": now - timedelta(days=40),
            "valid_end_time": (now - timedelta(days=5) if "过期" in name
                               else now + timedelta(days=fk.rng.randint(20, 70))),
            "status": "ENABLED" if "过期" not in name else "DISABLED",
            "remark": None,
            "created_at": now - timedelta(days=45), "updated_at": now - timedelta(days=3),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })

    normal_users = [u for u in users if u["status"] == "NORMAL"]
    g_rows = []
    issued = {}
    used = {}

    # (a) 已使用的券：与真实订单一一对应（order.discount_amount 已扣减）
    for oid, uid, disc, pay_time in coupon_orders:
        cid = c_rows[fk.rng.randrange(0, 4)]["id"]
        gid = g_seq()
        g_rows.append({
            "id": gid, "grant_no": "G%d-%d-%d" % (cid, uid, gid),
            "coupon_id": cid,
            "coupon_name": next(c["coupon_name"] for c in c_rows if c["id"] == cid),
            "user_id": uid, "batch_no": "BATCH-COUPON-01", "grant_type": "BATCH",
            "grant_amount": disc, "status": "USED",
            "grant_time": pay_time - timedelta(days=fk.rng.randint(0, 5)),
            "used_time": pay_time, "order_id": oid, "used_amount": disc,
            "operator_id": 2, "remark": "批量发券：开票推广",
            "created_at": pay_time - timedelta(days=3), "updated_at": pay_time,
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
        issued[cid] = issued.get(cid, 0) + 1
        used[cid] = used.get(cid, 0) + 1

    # (b) 未使用 / 已过期 / 已作废
    for _ in range(max(0, COUNTS["coupon"] - len(g_rows))):
        c = c_rows[fk.rng.randrange(0, 5)]
        u = fk.rng.choice(normal_users)
        gid = g_seq()
        st = fk.weighted([("UNUSED", .58), ("EXPIRED", .27), ("VOIDED", .15)])
        gt = now - timedelta(days=fk.rng.randint(0, 40), hours=fk.rng.randint(0, 23))
        g_rows.append({
            "id": gid, "grant_no": "G%d-%d-%d" % (c["id"], u["id"], gid),
            "coupon_id": c["id"], "coupon_name": c["coupon_name"],
            "user_id": u["id"], "batch_no": fk.rng.choice(["BATCH-COUPON-01", "BATCH-COUPON-02", None]),
            "grant_type": fk.weighted([("BATCH", .70), ("TARGETED", .25), ("REDEEM", .05)]),
            "grant_amount": c["discount_amount"] or c["max_discount"], "status": st,
            "grant_time": gt,
            "used_time": None, "order_id": None, "used_amount": None,
            "operator_id": 2, "remark": None,
            "created_at": gt, "updated_at": gt,
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
        issued[c["id"]] = issued.get(c["id"], 0) + 1

    for c in c_rows:
        c["issued_count"] = issued.get(c["id"], 0)
        c["used_count"] = used.get(c["id"], 0)

    # ---------- 兑换码：3 批次 ----------
    batches = [
        ("RC20261001AISLE", "十月南宁展会现场集章兑换", c_rows[3]["id"]),
        ("RC20261111GUOFENG", "%s兑换码" % on_sale[2]["title"], c_rows[4]["id"]),
        ("RC20261015PRESS", "媒体合作渠道兑换码", c_rows[0]["id"]),
    ]
    rc_rows = []
    for batch_no, batch_name, coupon_id in batches:
        for i in range(50):
            st = fk.weighted([("UNUSED", .70), ("USED", .22), ("VOIDED", .08)])
            created = now - timedelta(days=fk.rng.randint(1, 35))
            used_user = fk.rng.choice(normal_users) if st == "USED" else None
            rc_rows.append({
                "id": rc_seq(), "batch_no": batch_no, "batch_name": batch_name,
                "code": "".join(fk.rng.choice("ABCDEFGHJKLMNPQRSTUVWXYZ23456789") for _ in range(12)),
                "coupon_id": coupon_id,
                "coupon_name": next(c["coupon_name"] for c in c_rows if c["id"] == coupon_id),
                "status": st,
                "used_user_id": used_user["id"] if used_user else None,
                "used_time": (created + timedelta(days=fk.rng.randint(1, 5))) if used_user else None,
                "order_id": None,
                "valid_start_time": now - timedelta(days=40),
                "valid_end_time": now + timedelta(days=fk.rng.randint(15, 60)),
                "operator_id": 2, "remark": None,
                "created_at": created, "updated_at": created,
                "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
            })

    ds.extend("coupon", c_rows)
    ds.extend("coupon_grant", g_rows)
    ds.extend("redeem_code", rc_rows)


# =====================================================================
# 11. 管理域：管理员 / 操作日志 / 登录日志 / 库存流水 / 导出任务 / 撤销申请
# =====================================================================

DEMO_ADMINS = [
    (3004, "auditor01", "审核员01", "李审核", 1003, "负责报名、申证、留言审核"),
    (3005, "finance01", "财务01", "王财务", 1004, "负责退款复核与对账"),
    (3006, "viewer01", "只读01", "赵观察", 1006, "只读观察者，用于权限验证"),
]

OP_TEMPLATES = [
    ("活动管理", "创建活动", "adm:event:create", "POST", "/api/admin/events"),
    ("活动管理", "编辑活动", "adm:event:update", "PUT", "/api/admin/events/{id}"),
    ("活动管理", "活动上下架", "adm:event:publish", "POST", "/api/admin/events/{id}/publish"),
    ("票种管理", "新增票种", "adm:ticket-type:create", "POST", "/api/admin/ticket-types"),
    ("票种管理", "调整库存", "adm:ticket-type:stock", "POST", "/api/admin/ticket-types/{id}/stock"),
    ("订单管理", "关闭订单", "adm:order:close", "POST", "/api/admin/orders/{id}/close"),
    ("订单管理", "订单备注", "adm:order:remark", "PUT", "/api/admin/orders/{id}/remark"),
    ("退款审批", "初审通过", "adm:refund:first-review", "POST", "/api/admin/refunds/{id}/first-review"),
    ("退款审批", "复核通过", "adm:refund:final-review", "POST", "/api/admin/refunds/{id}/final-review"),
    ("退款审批", "驳回申请", "adm:refund:reject", "POST", "/api/admin/refunds/{id}/reject"),
    ("票务管理", "补发票券", "adm:ticket:reissue", "POST", "/api/admin/tickets/{id}/reissue"),
    ("票务管理", "作废票券", "adm:ticket:void", "POST", "/api/admin/tickets/{id}/void"),
    ("核销管理", "撤销核销", "adm:verify:revoke", "POST", "/api/admin/verify/{id}/revoke"),
    ("用户管理", "封禁用户", "adm:user:ban", "POST", "/api/admin/users/{id}/ban"),
    ("用户管理", "解封用户", "adm:user:unban", "POST", "/api/admin/users/{id}/unban"),
    ("实名审核", "实名通过", "adm:realname:audit", "POST", "/api/admin/realnames/{id}/audit"),
    ("报名管理", "批量审核", "adm:signup:audit", "POST", "/api/admin/signups/audit"),
    ("报名管理", "手工补签", "adm:signup:checkin", "POST", "/api/admin/signups/{id}/checkin"),
    ("通行证", "审核申证", "adm:pass:audit", "POST", "/api/admin/pass-applies/{id}/audit"),
    ("通行证", "吊销证件", "adm:pass:revoke", "POST", "/api/admin/passes/{id}/revoke"),
    ("留言管理", "审核留言", "adm:message:audit", "POST", "/api/admin/messages/{id}/audit"),
    ("留言管理", "处置举报", "adm:message:handle", "POST", "/api/admin/message-reports/{id}/handle"),
    ("营销管理", "批量发券", "adm:coupon:grant", "POST", "/api/admin/coupons/{id}/grant"),
    ("营销管理", "生成兑换码", "adm:redeem:create", "POST", "/api/admin/redeem-codes"),
    ("内容管理", "发布公告", "adm:notice:publish", "POST", "/api/admin/notices/{id}/publish"),
    ("内容管理", "修改轮播", "adm:banner:update", "PUT", "/api/admin/banners/{id}"),
    ("报表", "导出报表", "adm:report:export", "POST", "/api/admin/reports/export"),
    ("系统", "重置密码", "adm:system:admin:reset-pwd", "POST", "/api/admin/system/admins/{id}/reset-pwd"),
]


def build_admin_and_logs(ds, fk, orders, tickets, refunds, verify_rows, anchor, now):
    role_seq = Seq(3041)

    # ---------- 管理员 ----------
    admin_rows = []
    for aid, username, nickname, real_name, role_id, remark in DEMO_ADMINS:
        admin_rows.append({
            "id": aid, "username": username, "password": ADMIN_PWD_HASH,
            "nickname": nickname, "real_name": real_name,
            "phone": "1380000%04d" % (aid % 10000),
            "email": "%s@manzhan.example.com" % username,
            "avatar_url": None, "status": "ENABLED", "is_super": 0,
            "last_login_time": now - timedelta(hours=fk.rng.randint(1, 72)),
            "last_login_ip": "192.168.1.%d" % fk.rng.randint(2, 250),
            "pwd_update_time": now - timedelta(days=40),
            "need_change_pwd": 0,
            "remark": remark,
            "created_at": now - timedelta(days=45), "updated_at": now - timedelta(days=2),
            "created_by": 1, "updated_by": 1, "version": 0, "deleted": 0,
        })
    ds.extend("admin_user", admin_rows)
    for aid, _u, _n, _r, role_id, _rm in DEMO_ADMINS:
        ds.add("admin_user_role", {
            "id": role_seq(), "admin_user_id": aid, "role_id": role_id,
            "created_at": now - timedelta(days=45), "created_by": 1,
        })

    admin_meta = {1: "admin", 2: "operator", 3: "verifier"}
    for aid, username, *_ in DEMO_ADMINS:
        admin_meta[aid] = username

    # ---------- 操作日志 ----------
    target_ids = [t["id"] for t in tickets[::7]][:4000]
    order_ids = [o["id"] for o in orders[::5]][:2500]
    refund_ids = [r["id"] for r in refunds] or order_ids[:100]

    op_rows = []
    op_seq = Seq(3034)
    for _ in range(COUNTS["oplog"]):
        module, action, perm, method, url = fk.rng.choice(OP_TEMPLATES)
        aid = fk.rng.choices([1, 2, 3, 3004, 3005], weights=[.30, .34, .12, .14, .10], k=1)[0]
        t = now - timedelta(days=fk.rng.randint(0, 52), hours=fk.rng.randint(0, 23),
                            minutes=fk.rng.randint(0, 59), seconds=fk.rng.randint(0, 59))
        if t > now:
            t = now - timedelta(minutes=fk.rng.randint(1, 120))
        if "refund" in url:
            tid = str(fk.rng.choice(refund_ids))
            ttype = "refund_apply"
        elif "order" in url:
            tid = str(fk.rng.choice(order_ids))
            ttype = "order"
        elif "ticket" in url or "verify" in url:
            tid = str(fk.rng.choice(target_ids))
            ttype = "ticket"
        else:
            tid = str(fk.rng.choice(order_ids))
            ttype = "order"
        ok = fk.rng.random() < 0.94
        op_rows.append({
            "id": op_seq(), "admin_user_id": aid, "admin_username": admin_meta[aid],
            "module": module, "action": action, "perm_code": perm,
            "request_method": method, "request_url": url.replace("{id}", tid),
            "request_params": '{"id":"%s"}' % tid,
            "before_value": None, "after_value": None,
            "target_type": ttype, "target_id": tid,
            "result": "SUCCESS" if ok else "FAIL",
            "error_msg": None if ok else fk.rng.choice([
                "业务异常：40902 库存不足", "业务异常：40703 报名人数已达上限",
                "业务异常：40905 通行证状态不允许吊销", "参数校验失败：reason 不能为空"]),
            "ip": "192.168.1.%d" % fk.rng.randint(2, 250),
            "user_agent": fk.rng.choice([
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/141.0.0.0",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) Safari/605.1.15",
                "okhttp/4.12.0 (Android 14; com.manzhan.ops)",
            ]),
            "duration": fk.rng.randint(8, 1800),
            "operate_time": t, "created_at": t,
        })
    ds.extend("admin_operation_log", op_rows)

    # ---------- 登录日志 ----------
    login_rows = []
    l_seq = Seq(3035)
    for _ in range(COUNTS["loginlog"]):
        aid = fk.rng.choices([1, 2, 3, 3004, 3005, 3006], weights=[.3, .28, .2, .1, .07, .05], k=1)[0]
        t = now - timedelta(days=fk.rng.randint(0, 52), hours=fk.rng.randint(0, 23),
                            minutes=fk.rng.randint(0, 59))
        if t > now:
            t = now - timedelta(minutes=fk.rng.randint(1, 60))
        ok = fk.rng.random() < 0.90
        login_rows.append({
            "id": l_seq(), "admin_user_id": aid if ok else None,
            "username": admin_meta[aid], "login_type": "LOGIN",
            "result": "SUCCESS" if ok else "FAIL",
            "fail_reason": None if ok else fk.rng.choice(
                ["密码错误", "验证码错误", "账号已锁定", "账号已停用"]),
            "ip": "192.168.1.%d" % fk.rng.randint(2, 250),
            "location": fk.rng.choice(["广西壮族自治区", "南宁市", "柳州市", "本地局域网"]),
            "user_agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/141.0.0.0",
            "login_time": t, "created_at": t,
        })
    ds.extend("admin_login_log", login_rows)

    # ---------- 库存流水：每笔已付订单一条 SELL ----------
    st_seq = Seq(3036)
    st_rows = []
    items_by_order = {}
    for it in ds.rows["order_item"]:
        items_by_order.setdefault(it["order_id"], []).append(it)
    for o in orders:
        if o["status"] not in ("PAID", "COMPLETED", "REFUNDED", "REFUND_APPLYING"):
            continue
        for it in items_by_order.get(o["id"], []):
            st_rows.append({
                "id": st_seq(), "ticket_type_id": it["ticket_type_id"],
                "ticket_type_name": it["ticket_type_name"], "event_id": it["event_id"],
                "session_id": it["session_id"], "adjust_type": "SELL", "source": "PAY",
                "before_total_stock": None, "after_total_stock": None,
                "before_locked_stock": None, "after_locked_stock": None,
                "before_available_stock": None, "after_available_stock": None,
                "change_value": -it["quantity"],
                "reason": "支付成功售出 %d 张" % it["quantity"],
                "related_order_id": o["id"], "operator_id": None, "operator_name": None,
                "operate_time": o["pay_time"] or o["created_at"],
                "created_at": o["pay_time"] or o["created_at"],
            })
    # 手工调库存
    for _ in range(80):
        t = ds.rows["ticket_type"][fk.rng.randrange(len(ds.rows["ticket_type"]))]
        tm = now - timedelta(days=fk.rng.randint(0, 40), hours=fk.rng.randint(0, 23))
        if tm > now:
            tm = now - timedelta(hours=fk.rng.randint(1, 20))
        st_rows.append({
            "id": st_seq(), "ticket_type_id": t["id"], "ticket_type_name": t["name"],
            "event_id": t["event_id"], "session_id": t["session_id"],
            "adjust_type": fk.rng.choice(["INCREASE", "DECREASE", "SET"]),
            "source": "MANUAL", "before_total_stock": None, "after_total_stock": None,
            "before_locked_stock": None, "after_locked_stock": None,
            "before_available_stock": None, "after_available_stock": None,
            "change_value": fk.rng.choice([-200, -100, 50, 100, 200]),
            "reason": fk.rng.choice(["主办方追加放票", "场地扩容增加库存", "预留工作票回收重售",
                                     "误设置库存，回退修正"]),
            "related_order_id": None, "operator_id": 2, "operator_name": "运营",
            "operate_time": tm, "created_at": tm,
        })
    # 系统侧流水：LOCK（下单锁库）/ UNLOCK（关单释放）/ ROLLBACK（退款回滚）
    # 覆盖 adjust_type 七值，供管理端「库存流水」筛选与排查
    sys_plan = [("LOCK", "ORDER", .34, "下单锁定库存"),
                ("UNLOCK", "CANCEL", .33, "超时关单释放锁定库存"),
                ("ROLLBACK", "REFUND", .33, "退款回滚库存")]
    for _ in range(120):
        at, src, _w, reason = fk.rng.choice(sys_plan)
        t = ds.rows["ticket_type"][fk.rng.randrange(len(ds.rows["ticket_type"]))]
        tm = now - timedelta(days=fk.rng.randint(0, 40), hours=fk.rng.randint(0, 23))
        if tm > now:
            tm = now - timedelta(hours=fk.rng.randint(1, 20))
        st_rows.append({
            "id": st_seq(), "ticket_type_id": t["id"], "ticket_type_name": t["name"],
            "event_id": t["event_id"], "session_id": t["session_id"],
            "adjust_type": at, "source": src,
            "before_total_stock": t["total_stock"], "after_total_stock": t["total_stock"],
            "before_locked_stock": None, "after_locked_stock": None,
            "before_available_stock": None, "after_available_stock": None,
            "change_value": fk.rng.choice([-2, -1, 1, 2]),
            "reason": reason, "related_order_id": None,
            "operator_id": None, "operator_name": None,
            "operate_time": tm, "created_at": tm,
        })
    ds.extend("stock_adjust_log", st_rows)

    # ---------- 导出任务 ----------
    et_seq = Seq(3033)
    exports = ["ORDER", "SIGNUP", "VERIFY", "SALES", "SESSION", "REFUND", "USER", "REDEEM_CODE"]
    et_rows = []
    for i in range(20):
        st = fk.weighted([("SUCCESS", .70), ("FAILED", .12), ("RUNNING", .08), ("QUEUED", .10)])
        t = now - timedelta(days=fk.rng.randint(0, 30), hours=fk.rng.randint(0, 23))
        if t > now:
            t = now - timedelta(hours=fk.rng.randint(1, 20))
        et_rows.append({
            "id": et_seq(), "task_id": "EXP" + t.strftime("%Y%m%d%H%M%S") + "%04d" % i,
            "export_type": fk.rng.choice(exports),
            "params": '{"pageSize":10000}',
            "file_name": "导出-%s.xlsx" % exports[i % len(exports)],
            "status": st,
            "total_rows": fk.rng.randint(120, 9000) if st == "SUCCESS" else None,
            "file_path": "exports/%s.xlsx" % t.strftime("%Y%m%d") if st == "SUCCESS" else None,
            "error_msg": "导出数据量超过上限，请缩小时间范围" if st == "FAILED" else None,
            "operator_id": fk.rng.choice([1, 2, 3005]),
            "operator_name": fk.rng.choice(["超级管理员", "运营", "财务01"]),
            "created_at": t,
            "finished_at": t + timedelta(minutes=fk.rng.randint(1, 40)) if st in ("SUCCESS", "FAILED") else None,
        })
    ds.extend("export_task", et_rows)

    # ---------- 核销撤销申请 ----------
    revoked = [v for v in verify_rows if v["is_revoked"] == 1]
    normal = [v for v in verify_rows if v["is_revoked"] == 0]
    fk.rng.shuffle(normal)
    vra_seq = Seq(3038)
    vra_rows = []
    plan = ([("APPROVED", v) for v in revoked[:6]] +
            [("PENDING", v) for v in normal[:6]] +
            [("REJECTED", v) for v in normal[6:9]])
    for st, v in plan:
        t = v["verify_time"] + timedelta(minutes=fk.rng.randint(5, 90))
        if t > now:
            t = now - timedelta(minutes=fk.rng.randint(5, 50))
        vra_rows.append({
            "id": vra_seq(), "apply_no": "VR" + t.strftime("%Y%m%d") + "%010d" % vra_seq.n,
            "verify_record_id": v["id"], "ticket_no": v["ticket_no"],
            "ticket_id": v["ticket_id"], "event_id": v["event_id"],
            "session_id": v["session_id"],
            "applicant_id": 3, "applicant_name": "核销员",
            "reason": fk.rng.choice(["客人误扫，实际未入场", "设备重复读取，需撤销一次",
                                     "儿童票误按成人票核销", "闸机故障导致重复记录"]),
            "apply_ip": "192.168.1.%d" % fk.rng.randint(2, 250),
            "audit_status": st,
            "auditor_id": 1 if st != "PENDING" else None,
            "auditor_name": "超级管理员" if st != "PENDING" else None,
            "audit_time": (t + timedelta(minutes=fk.rng.randint(3, 60))) if st != "PENDING" else None,
            "audit_opinion": ("情况属实，已撤销" if st == "APPROVED" else
                              ("证据不足，请补充现场照片" if st == "REJECTED" else None)),
            "revoke_time": (t + timedelta(minutes=fk.rng.randint(61, 120))) if st == "APPROVED" else None,
            "created_at": t, "updated_at": t,
            "created_by": 3, "updated_by": 3, "version": 0, "deleted": 0,
        })
    ds.extend("verify_revoke_apply", vra_rows)


# =====================================================================
# 12. 清空 / 导入 / 校验
# =====================================================================

TRUNCATE_TABLES = [
    "verify_revoke_apply", "verify_record", "transfer_record", "ticket", "payment_record",
    "refund_apply", "order_item", "order", "cart_item", "cart",
    "pass", "pass_apply", "signup_checkin", "signup_material", "signup_record", "signup_item",
    "message_report", "message", "volunteer_attendance", "volunteer_profile",
    "coupon_grant", "coupon", "redeem_code", "notice", "banner", "event_image",
    "stock_adjust_log", "export_task", "admin_operation_log", "admin_login_log",
    "ticket_type", "event_session", "event",
]


def do_reset():
    print("[reset] 清空业务表 …")
    sql = ["SET FOREIGN_KEY_CHECKS = 0;"]
    for t in TRUNCATE_TABLES:
        sql.append("TRUNCATE TABLE `%s`;" % t)
    sql.append("DELETE FROM `user` WHERE id NOT IN (%s);" % ",".join(str(x) for x in REAL_USER_IDS))
    # 真实账号名下还可能残留 seed_user_demo.py 克隆的 5e18 段实名，一并清掉
    sql.append("DELETE FROM `realname` WHERE user_id NOT IN (%s) "
               "OR id BETWEEN 5000000000000000000 AND 5999999999999999999;"
               % ",".join(str(x) for x in REAL_USER_IDS))
    sql.append("DELETE FROM `admin_user` WHERE id NOT IN (%s);" % ",".join(str(x) for x in KEEP_ADMIN_IDS))
    sql.append("DELETE FROM `admin_user_role` WHERE admin_user_id NOT IN (%s);" % ",".join(str(x) for x in KEEP_ADMIN_IDS))
    sql.append("DELETE FROM `cms_config`;")
    # 真实账号的实名可能被上面清掉（旧克隆的 5e18 段），冗余标记要跟着回落
    sql.append("UPDATE `user` u SET u.realname_verified = 0 WHERE u.realname_verified = 1 "
               "AND NOT EXISTS (SELECT 1 FROM realname r WHERE r.user_id = u.id "
               "AND r.verify_status = 'VERIFIED' AND r.deleted = 0);")
    sql.append("SET FOREIGN_KEY_CHECKS = 1;")
    run_sql("\n".join(sql))
    print("[reset] 完成（保留：admin/operator/verifier、2 个真实微信账号、字典/菜单/角色/敏感词/文件台账）")


def write_bundle(out_dir, target, written, scale, anchor, now):
    """把分表分片合并成**一份**可交付的填充数据 SQL。

    仓库里只保留两份 SQL：
      - 初始化：manzhan-common/.../db/migration/V1__baseline.sql（建表 + 系统种子）
      - 填充  ：docs/tests/seed_demo_data.sql（本函数产出）
    分片仍然存在，但只写到临时目录（.verify-tmp/gen），用于失败重试与排障，不进仓库。
    """
    files = sorted(f for f in os.listdir(out_dir) if f.endswith(".sql"))
    if not files:
        raise SystemExit("没有可合并的 SQL 分片：%s" % out_dir)

    rows_by_table = {t: n for t, n, _p, _s in written}
    total_rows = sum(rows_by_table.values())

    head = [
        "-- =====================================================================",
        "-- 漫展票务 · 示例数据集（填充数据）",
        "-- =====================================================================",
        "-- 配套初始化：manzhan-common/src/main/resources/db/migration/V1__baseline.sql",
        "-- 生成器    ：scripts/gen_demo_dataset.py",
        "-- 说明书    ：docs/tests/DEMO-DATASET.md",
        "-- 生成时间  ：%s" % now.strftime("%Y-%m-%d %H:%M:%S"),
        "-- 时间锚点  ：%s（活动/订单按此日期前后铺开）" % anchor.strftime("%Y-%m-%d"),
        "-- 规模      ：%d 个用户 / %d 张表 / 共 %d 行" % (scale, len(files), total_rows),
        "--",
        "-- 【执行方式】",
        "--   1) 确认库已由 V1__baseline.sql 建好（Flyway 启动时自动执行，或 reinit-db.ps1）",
        "--   2) mariadb -uroot -p --default-character-set=utf8mb4 manzhan_ticket \\",
        "--        < docs/tests/seed_demo_data.sql",
        "--   3) 清 Redis 缓存：",
        "--        biz:stock:ticket_type:*  c:cache:order:summary:*  c:cache:ticket:summary:*",
        "--   也可以直接用 scripts/reseed_demo.ps1（备份 + 重建 + 42 项校验 + 清缓存一条龙）",
        "--",
        "-- 【三条纪律】",
        "--   1. 仅用于本地开发/演示库，严禁进入 dev / remote / prod 任何环境；",
        "--   2. 含虚构个人身份（姓名/证件/手机号），密文用 local profile 密钥现算，",
        "--      换环境换密钥后管理端「实名明文查看」会返回 40002 —— 预期行为；",
        "--   3. 本文件是纯 INSERT，不写 flyway_schema_history；",
        "--      在已有数据的库上执行会撞主键，需先清空业务表（见文件末尾「附录」）。",
        "--",
        "-- 【各表行数】",
    ]
    for table in Dataset.ORDER:
        if table in rows_by_table:
            head.append("--   %-24s %8d" % (table, rows_by_table[table]))
    head.append("-- =====================================================================")
    head.append("")
    head.append("SET NAMES utf8mb4;")
    head.append("SET UNIQUE_CHECKS = 0;")
    head.append("")

    with open(target, "w", encoding="utf-8", newline="\n") as out:
        out.write("\n".join(head) + "\n")
        for idx, f in enumerate(files, 1):
            table = next((t for t in Dataset.ORDER if f.endswith("_%s.sql" % t)), None)
            n = rows_by_table.get(table, 0)
            out.write("-- ---------- %02d. %s（%d 行）----------\n" % (idx, table or f, n))
            with open(os.path.join(out_dir, f), encoding="utf-8") as src:
                body = src.read()
            # 去掉分片自带的会话设置，全文只在头部设一次
            body = "\n".join(ln for ln in body.splitlines()
                             if not ln.startswith("SET NAMES") and not ln.startswith("SET UNIQUE_CHECKS"))
            out.write(body.strip() + "\n\n")

        out.write("SET UNIQUE_CHECKS = 1;\n\n")
        out.write("-- =====================================================================\n")
        out.write("-- 附录：清空脚本（在已有数据的库上执行本文件前，取消下面注释先跑一遍）\n")
        out.write("--       注意：TRUNCATE 不可回滚；正式执行前请先 mariadb-dump 备份。\n")
        out.write("--       保留：admin/operator/verifier、真实微信账号、字典/菜单/角色/敏感词/文件台账\n")
        out.write("-- =====================================================================\n")
        out.write("-- SET FOREIGN_KEY_CHECKS = 0;\n")
        for t in TRUNCATE_TABLES:
            out.write("-- TRUNCATE TABLE `%s`;\n" % t)
        out.write("-- DELETE FROM `user` WHERE id NOT IN (%s);\n"
                  % ", ".join(str(x) for x in REAL_USER_IDS))
        out.write("-- DELETE FROM `realname` WHERE user_id NOT IN (%s)\n"
                  % ", ".join(str(x) for x in REAL_USER_IDS))
        out.write("--   OR id BETWEEN 5000000000000000000 AND 5999999999999999999;\n")
        out.write("-- DELETE FROM `admin_user` WHERE id NOT IN (%s);\n"
                  % ", ".join(str(x) for x in KEEP_ADMIN_IDS))
        out.write("-- DELETE FROM `admin_user_role` WHERE admin_user_id NOT IN (%s);\n"
                  % ", ".join(str(x) for x in KEEP_ADMIN_IDS))
        out.write("-- DELETE FROM `cms_config`;\n")
        out.write("-- SET FOREIGN_KEY_CHECKS = 1;\n")

    size = os.path.getsize(target)
    return target, total_rows, size


def do_apply(out_dir):
    files = sorted(f for f in os.listdir(out_dir) if f.endswith(".sql"))
    if not files:
        raise SystemExit("没有可导入的 SQL 分片：%s" % out_dir)
    t0 = time.time()
    total = 0
    for f in files:
        path = os.path.join(out_dir, f)
        size = os.path.getsize(path)
        total += size
        run_file(path)
        print("  ✓ %-32s %6.1f MB" % (f, size / 1024 / 1024))
    print("[apply] %d 个分片 / %.1f MB / %.1f 秒" % (len(files), total / 1024 / 1024, time.time() - t0))


CHECKS = [
    # ---------- 库存 ----------
    ("库存恒等 total = sold + locked + available",
     "SELECT COUNT(*) FROM ticket_type WHERE total_stock <> sold_stock + locked_stock + available_stock"),
    ("库存分量不得为负",
     "SELECT COUNT(*) FROM ticket_type WHERE available_stock < 0 OR sold_stock < 0 OR locked_stock < 0"),
    # ---------- 订单 ----------
    ("订单金额/数量与明细一致",
     "SELECT COUNT(*) FROM `order` o JOIN (SELECT order_id, SUM(total_amount) s, COUNT(*) c "
     "FROM order_item GROUP BY order_id) i ON i.order_id = o.id "
     "WHERE o.total_amount <> i.s OR o.item_count <> i.c "
     "OR o.pay_amount <> o.total_amount - o.discount_amount"),
    ("订单票数与实际票券行数一致（转赠产出新票的场景本数据集不涉及）",
     "SELECT COUNT(*) FROM (SELECT o.id, o.ticket_count, "
     "COUNT(t.id) c FROM `order` o LEFT JOIN ticket t ON t.order_id = o.id "
     "GROUP BY o.id, o.ticket_count HAVING o.ticket_count <> c) x"),
    ("待支付/已关闭订单不得有票券",
     "SELECT COUNT(*) FROM `order` o JOIN ticket t ON t.order_id = o.id "
     "WHERE o.status IN ('PENDING_PAY','CLOSED')"),
    ("已付订单必须有成功支付流水",
     "SELECT COUNT(*) FROM `order` o WHERE o.status IN ('PAID','COMPLETED','REFUNDED','REFUND_APPLYING') "
     "AND NOT EXISTS (SELECT 1 FROM payment_record p WHERE p.order_id = o.id "
     "AND p.status IN ('SUCCESS','REFUNDED','PARTIAL_REFUND'))"),
    ("待支付流水不得有微信交易号",
     "SELECT COUNT(*) FROM payment_record WHERE status = 'PENDING' AND transaction_id IS NOT NULL"),
    ("已完成订单必须有完成时间",
     "SELECT COUNT(*) FROM `order` WHERE status = 'COMPLETED' AND finish_time IS NULL"),
    ("已退订单退款金额等于实付",
     "SELECT COUNT(*) FROM `order` WHERE status = 'REFUNDED' AND refunded_amount <> paid_amount"),
    # ---------- 票券 / 核销 ----------
    ("票券实名绑定完整",
     "SELECT COUNT(*) FROM ticket t LEFT JOIN realname r ON r.id = t.realname_id "
     "WHERE r.id IS NULL OR t.realname_mask IS NULL"),
    ("used_count 与有效核销记录数一致",
     "SELECT COUNT(*) FROM (SELECT t.id, t.used_count, COUNT(v.id) c FROM ticket t "
     "LEFT JOIN verify_record v ON v.ticket_id = t.id AND v.is_revoked = 0 "
     "GROUP BY t.id, t.used_count HAVING t.used_count <> c) x"),
    ("USED 必已用尽入场次数，UNUSED 必未用尽",
     "SELECT COUNT(*) FROM ticket WHERE (status = 'USED' AND used_count < entry_limit) "
     "OR (status = 'UNUSED' AND used_count >= entry_limit)"),
    ("未使用票券不得已过期",
     "SELECT COUNT(*) FROM ticket WHERE status = 'UNUSED' AND expire_time < NOW()"),
    ("入场次数超过上限",
     "SELECT COUNT(*) FROM (SELECT ticket_id FROM verify_record WHERE is_revoked = 0 "
     "GROUP BY ticket_id HAVING COUNT(*) > MAX(entry_seq)) x"),
    ("作废票券必须有作废原因",
     "SELECT COUNT(*) FROM ticket WHERE status = 'VOIDED' AND void_reason IS NULL"),
    ("撤销申请与核销记录状态自洽",
     "SELECT COUNT(*) FROM verify_revoke_apply a LEFT JOIN verify_record v ON v.id = a.verify_record_id "
     "WHERE v.id IS NULL OR (a.audit_status = 'APPROVED' AND (a.revoke_time IS NULL OR v.is_revoked <> 1))"),
    # ---------- 退款 ----------
    ("退款七态全覆盖",
     "SELECT 7 - COUNT(DISTINCT status) FROM refund_apply"),
    ("退款各状态字段完整（待初审不得有审批人）",
     "SELECT COUNT(*) FROM refund_apply WHERE (status = 'APPLIED' AND first_reviewer_id IS NOT NULL) "
     "OR (status = 'FIRST_APPROVED' AND (first_review_time IS NULL OR final_reviewer_id IS NOT NULL)) "
     "OR (status IN ('APPROVED') AND final_review_time IS NULL) "
     "OR (status IN ('REFUNDING','REFUNDED','FAILED') AND (out_refund_no IS NULL OR actual_amount IS NULL)) "
     "OR (status = 'REFUNDED' AND (refund_time IS NULL OR wx_refund_id IS NULL)) "
     "OR (status = 'FAILED' AND fail_reason IS NULL)"),
    ("已退款订单与退款单一致",
     "SELECT COUNT(*) FROM refund_apply r JOIN `order` o ON o.id = r.order_id "
     "WHERE r.status = 'REFUNDED' AND o.status <> 'REFUNDED'"),
    ("退款金额不得超过订单实付",
     "SELECT COUNT(*) FROM refund_apply r JOIN `order` o ON o.id = r.order_id "
     "WHERE r.apply_amount > o.paid_amount OR r.actual_amount > o.paid_amount"),
    # ---------- 用户 / 实名 ----------
    ("实名冗余标记与实名表一致",
     "SELECT COUNT(*) FROM `user` u WHERE u.realname_verified = 1 "
     "AND NOT EXISTS (SELECT 1 FROM realname r WHERE r.user_id = u.id AND r.verify_status = 'VERIFIED')"),
    ("每种证件类型至少一条",
     "SELECT 6 - COUNT(DISTINCT id_type) FROM realname"),
    # ---------- 报名 / 志愿者 ----------
    ("报名四态全覆盖",
     "SELECT 4 - COUNT(DISTINCT status) FROM signup_record"),
    ("报名已通过人数与实际一致",
     "SELECT COUNT(*) FROM (SELECT i.id, i.approved_count, COUNT(r.id) c FROM signup_item i "
     "LEFT JOIN signup_record r ON r.signup_item_id = i.id AND r.status = 'APPROVED' "
     "GROUP BY i.id, i.approved_count HAVING i.approved_count <> c) x"),
    ("报名签到标记与签到流水一致",
     "SELECT COUNT(*) FROM signup_record r WHERE r.checked_in = 1 "
     "AND NOT EXISTS (SELECT 1 FROM signup_checkin c WHERE c.signup_record_id = r.id)"),
    ("志愿者出勤与报名一致",
     "SELECT COUNT(*) FROM volunteer_attendance va LEFT JOIN signup_record sr ON sr.id = va.signup_record_id "
     "WHERE sr.id IS NULL OR sr.status <> 'APPROVED' OR sr.checked_in <> 1"),
    ("志愿者档案出勤次数与流水一致",
     "SELECT COUNT(*) FROM (SELECT p.id, p.attendance_count, COUNT(va.id) c FROM volunteer_profile p "
     "LEFT JOIN volunteer_attendance va ON va.user_id = p.user_id "
     "GROUP BY p.id, p.attendance_count HAVING p.attendance_count <> c) x"),
    # ---------- 通行证 ----------
    ("通行证八类全覆盖", "SELECT 8 - COUNT(DISTINCT `type`) FROM pass"),
    ("通行证状态与有效期自洽",
     "SELECT COUNT(*) FROM pass WHERE (status = 'EXPIRED' AND valid_end > NOW()) "
     "OR (status = 'UNUSED' AND valid_end < NOW())"),
    ("申证通过必须已发证",
     "SELECT COUNT(*) FROM pass_apply a WHERE a.audit_status = 'APPROVED' "
     "AND NOT EXISTS (SELECT 1 FROM pass p WHERE p.pass_apply_id = a.id)"),
    ("报名发证幂等（同一报名只能一张证）",
     "SELECT COUNT(*) FROM (SELECT source_signup_record_id FROM pass WHERE source = 'SIGNUP' "
     "GROUP BY source_signup_record_id HAVING COUNT(*) > 1) x"),
    ("实体证编号不得重复",
     "SELECT COUNT(*) FROM (SELECT event_id, physical_pass_no FROM pass "
     "WHERE physical_pass_no IS NOT NULL GROUP BY event_id, physical_pass_no HAVING COUNT(*) > 1) x"),
    # ---------- 营销 / 内容 ----------
    ("券已发放数与发放记录一致",
     "SELECT COUNT(*) FROM (SELECT c.id, c.issued_count, COUNT(g.id) n FROM coupon c "
     "LEFT JOIN coupon_grant g ON g.coupon_id = c.id GROUP BY c.id, c.issued_count "
     "HAVING c.issued_count <> n) x"),
    ("券已使用数与 USED 记录一致",
     "SELECT COUNT(*) FROM (SELECT c.id, c.used_count, "
     "COUNT(CASE WHEN g.status = 'USED' THEN 1 END) n FROM coupon c "
     "LEFT JOIN coupon_grant g ON g.coupon_id = c.id GROUP BY c.id, c.used_count "
     "HAVING c.used_count <> n) x"),
    ("已使用券必须关联订单且抵扣额一致",
     "SELECT COUNT(*) FROM coupon_grant g LEFT JOIN `order` o ON o.id = g.order_id "
     "WHERE g.status = 'USED' AND (g.order_id IS NULL OR g.used_amount <> o.discount_amount)"),
    ("留言四态全覆盖", "SELECT 4 - COUNT(DISTINCT status) FROM message"),
    ("每个活动最多一条置顶留言",
     "SELECT COUNT(*) FROM (SELECT event_id FROM message WHERE is_top = 1 "
     "GROUP BY event_id HAVING COUNT(*) > 1) x"),
    ("留言举报数与举报记录一致",
     "SELECT COUNT(*) FROM (SELECT m.id, m.report_count, COUNT(r.id) n FROM message m "
     "LEFT JOIN message_report r ON r.message_id = m.id GROUP BY m.id, m.report_count "
     "HAVING m.report_count <> n) x"),
    # ---------- 活动 / 场次 ----------
    ("活动五态全覆盖", "SELECT 5 - COUNT(DISTINCT status) FROM event"),
    ("场次售票量不得超过容量",
     "SELECT COUNT(*) FROM (SELECT s.id FROM event_session s JOIN ticket t ON t.session_id = s.id "
     "WHERE s.capacity IS NOT NULL GROUP BY s.id, s.capacity HAVING COUNT(t.id) > s.capacity) x"),
    ("今天必须有启用场次（值班台前置）",
     "SELECT IF(COUNT(*) > 0, 0, 1) FROM event_session WHERE session_date = CURDATE() AND status = 'ENABLED'"),
    ("在售活动必须有上架时间",
     "SELECT COUNT(*) FROM event WHERE status IN ('ON_SALE','FINISHED','OFF_SHELF') AND publish_time IS NULL"),
]


def do_verify():
    print("\n[verify] 一致性校验")
    bad = 0
    for name, sql in CHECKS:
        try:
            out = run_sql(sql).strip().splitlines()
            val = int(out[0]) if out and out[0] not in ("", "NULL") else 0
        except Exception as ex:
            print("  ✗ %-46s 执行失败：%s" % (name, str(ex)[:120]))
            bad += 1
            continue
        if val <= 0:
            print("  ✓ %s" % name)
        else:
            print("  ✗ %-46s → %d 条不合规" % (name, val))
            bad += 1
    print("[verify] %d 项检查，%d 项未通过" % (len(CHECKS), bad))
    return bad


def do_stats():
    print("\n[stats] 数据规模")
    tables = ["user", "realname", "event", "event_session", "ticket_type", "banner",
              "`order`", "order_item", "payment_record", "ticket", "verify_record",
              "refund_apply", "transfer_record", "pass", "pass_apply",
              "signup_item", "signup_record", "signup_material", "signup_checkin",
              "volunteer_profile", "volunteer_attendance", "message", "message_report",
              "coupon", "coupon_grant", "redeem_code", "notice", "event_image",
              "stock_adjust_log", "export_task", "admin_operation_log", "admin_login_log",
              "verify_revoke_apply", "cart", "cart_item"]
    for t in tables:
        n = run_sql("SELECT COUNT(*) FROM %s" % t).strip()
        print("  %-24s %8s" % (t.strip("`"), n))


# =====================================================================
# 13. 入口
# =====================================================================


# =====================================================================
# 14. --seed-me：把「全状态样本」铺到你自己的真实账号上
# =====================================================================


def query_dicts(sql, columns):
    out = run_sql(sql)
    rows = []
    for line in out.splitlines():
        if not line.strip():
            continue
        parts = line.split("\t")
        # mariadb CLI 把 SQL NULL 输出成字符串 "NULL"，必须归一，否则 int() 会炸
        rows.append({c: (None if v == "NULL" else v) for c, v in zip(columns, parts)})
    return rows


def seed_me(target, out_dir):
    """为真实账号生成一套「每个状态至少一条」的样本。

    为什么单独一段而不是混进主流程：真实账号的 openid 是微信登录时写进去的，
    主数据集是按 3001… 号段新建用户，两者不在同一批；
    而小程序「我的」页面只看当前登录用户的 user_id，因此必须额外挂一份数据。
    """
    print("[seed-me] 目标：%s" % target)
    sql_target = target.replace("'", "''")
    rows = query_dicts(
        "SELECT id, nickname, IFNULL(phone_mask,'') FROM `user` "
        "WHERE (nickname = '%s' OR id = '%s') AND deleted = 0 ORDER BY id DESC LIMIT 1"
        % (sql_target, sql_target), ["id", "nickname", "phone_mask"])
    if not rows:
        raise SystemExit("找不到用户：%s（请先在微信开发者工具里登录一次小程序）" % target)
    uid = int(rows[0]["id"])
    nick = rows[0]["nickname"]
    print("            user_id=%d (%s)" % (uid, nick))

    schema = fetch_schema()
    ds = Dataset(schema)
    # 每个账号一个专属主键块：5e18 + (uid % 10000) * 1e12
    # 这样多个真实账号的样本互不重叠，且同一账号可以反复执行（先清本块再写）
    block_lo = 5 * 10 ** 18 + (uid % 10000) * 10 ** 12
    block_hi = block_lo + 10 ** 12 - 1
    seq_base = block_lo
    counter = {"n": 0}
    # 唯一串（订单号/票号/申证号…）也要按账号错开，否则两个账号会撞 uk_order_no
    uoff = 90000000 + (uid % 10000) * 1000

    # 幂等：清掉本账号上一次的样本（只动自己的号段）
    for tbl in ("order_item", "payment_record", "verify_record", "refund_apply",
                "transfer_record", "ticket", "`order`", "pass", "pass_apply",
                "signup_checkin", "signup_record", "volunteer_attendance",
                "volunteer_profile", "coupon_grant", "message", "realname"):
        run_sql("DELETE FROM %s WHERE id BETWEEN %d AND %d" % (tbl, block_lo, block_hi))

    def nid():
        counter["n"] += 1
        return seq_base + counter["n"]

    # ---------- 实名：没有就补两条（一个账号 + 一位同行人）----------
    rels = query_dicts(
        "SELECT id, real_name_mask FROM realname WHERE user_id = %d AND verify_status = 'VERIFIED' "
        "AND deleted = 0 ORDER BY is_default DESC" % uid, ["id", "mask"])
    if not rels:
        fk0 = Faker(uid)
        for k in range(2):
            name = fk0.real_name()
            no = fk0.idcard()
            rid = nid()
            ds.add("realname", {
                "id": rid, "user_id": uid,
                "real_name_cipher": enc(name), "real_name_mask": mask_name(name),
                "id_type": "ID_CARD", "id_card_cipher": enc(no), "id_card_hash": hash_idcard(no),
                "id_card_mask": mask_idcard(no), "verify_status": "VERIFIED",
                "verify_channel": "MANUAL_AUDIT", "verify_time": datetime.now(),
                "is_default": 1 if k == 0 else 0, "last_used_at": None,
                "created_at": datetime.now(), "updated_at": datetime.now(),
                "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            })
            rels.append({"id": str(rid), "mask": mask_name(name)})
        run_sql("UPDATE `user` SET realname_verified = 1 WHERE id = %d" % uid)
    rel_ids = [int(r["id"]) for r in rels]
    rel_masks = {int(r["id"]): r["mask"] for r in rels}
    print("            实名 %d 条" % len(rel_ids))

    # ---------- 活动 / 场次 / 票种 ----------
    now = datetime.now()
    today = now.date()
    ev_rows = query_dicts(
        "SELECT id, `status`, start_time, end_time, title FROM event WHERE deleted = 0 "
        "ORDER BY start_time", ["id", "status", "start", "end", "title"])
    ev = []
    for r in ev_rows:
        st = datetime.strptime(r["start"][:19], "%Y-%m-%d %H:%M:%S")
        en = datetime.strptime(r["end"][:19], "%Y-%m-%d %H:%M:%S")
        ev.append({"id": int(r["id"]), "status": r["status"], "start": st, "end": en, "title": r["title"]})

    on_sale = [e for e in ev if e["status"] == "ON_SALE"]
    done = [e for e in ev if e["status"] == "FINISHED"]
    if not on_sale or not done:
        raise SystemExit("数据集里缺少在售/已结束活动，请先跑主生成流程")

    def ttypes_of(eid):
        return query_dicts(
            "SELECT id, session_id, name, ticket_category, price, entry_limit, session_bind_type "
            "FROM ticket_type WHERE event_id = %d AND deleted = 0 AND status IN ('ON_SALE','OFF_SHELF','SOLD_OUT') "
            "ORDER BY sort" % eid,
            ["id", "session_id", "name", "category", "price", "entry_limit", "bind"])

    def session_of(sid):
        if not sid:
            return None
        r = query_dicts("SELECT id, session_name, session_date, end_time FROM event_session WHERE id = %d" % int(sid),
                        ["id", "name", "date", "end"])
        return r[0] if r else None

    # 今天正在进行的活动：找当天有启用场次的活动
    today_ev = None
    for e in on_sale:
        r = query_dicts("SELECT id FROM event_session WHERE event_id = %d AND session_date = CURDATE() "
                        "AND status = 'ENABLED' LIMIT 1" % e["id"], ["id"])
        if r:
            today_ev = e
            break
    if today_ev is None:
        today_ev = on_sale[0]

    # 挑「可选票种最多」的未来活动：一证一票约束下，票种越多能挂的样本越多
    cand_future = [e for e in on_sale if e["start"].date() > today
                   and [t for t in ttypes_of(e["id"]) if "待开售" not in t["name"]]]
    future_ev = max(cand_future, key=lambda e: len(
        [t for t in ttypes_of(e["id"]) if "待开售" not in t["name"]]))
    # 已结束活动里挑「最近一届且有票种」的（纯报名活动没有票种，不能拿来造订单）
    past_ev = next(e for e in reversed(done) if ttypes_of(e["id"]))

    dedup = set()

    def alloc(sess_id, cat, prefer=0):
        order = rel_ids[prefer:] + rel_ids[:prefer]
        for rid in order:
            k = (rid, int(sess_id) if sess_id else 0, cat)
            if k not in dedup:
                dedup.add(k)
                return rid
        raise SystemExit("该账号实名不足，无法再为同一场次同票种出票")

    # ---------- 订单 ----------
    o_seq = {"n": 0}

    def new_order(ev_obj, tt, status, order_time, qty=1, discount=0, ticket_state="UNUSED",
                  pay=True, extra=None):
        o_seq["n"] += 1
        oid = nid()
        ono = "MZ" + order_time.strftime("%Y%m%d") + "%08d" % (uoff + o_seq["n"])
        sess = session_of(tt["session_id"])
        amount = int(tt["price"]) * qty
        pay_amount = amount - discount
        pay_time = order_time + timedelta(minutes=6) if pay else None
        expire = order_time + timedelta(minutes=15)
        if status == "PENDING_PAY":
            expire = now + timedelta(days=7)     # 安全区：不被超时任务关掉
        iid = nid()
        tick_count = qty if pay else 0
        ds.add("order_item", {
            "id": iid, "order_id": oid, "order_no": ono, "user_id": uid,
            "event_id": ev_obj["id"], "session_id": tt["session_id"] and int(tt["session_id"]),
            "ticket_type_id": int(tt["id"]), "ticket_type_name": tt["name"],
            "session_name": sess["name"] if sess else None,
            "ticket_category": tt["category"], "unit_price": int(tt["price"]),
            "quantity": qty, "total_amount": amount, "ticket_count": tick_count,
            "refund_quantity": qty if status == "REFUNDED" else 0,
            "entry_limit_snapshot": int(tt["entry_limit"]),
            "created_at": order_time, "updated_at": pay_time or order_time,
            "created_by": uid, "updated_by": uid, "version": 0,
        })
        ds.add("order", {
            "id": oid, "order_no": ono, "user_id": uid, "event_id": ev_obj["id"],
            "total_amount": amount, "discount_amount": discount,
            "pay_amount": pay_amount, "paid_amount": pay_amount if pay else 0,
            "refunded_amount": pay_amount if status == "REFUNDED" else 0,
            "item_count": 1, "ticket_count": tick_count, "status": status,
            "pay_type": "WXPAY" if pay else None, "pay_time": pay_time,
            "expire_time": expire,
            "close_time": order_time + timedelta(minutes=15) if status == "CLOSED" else None,
            "close_reason": "支付超时自动关闭（BR-ORD-002）" if status == "CLOSED" else None,
            "finish_time": ev_obj["end"] if status == "COMPLETED" else None,
            "contact_name": nick, "contact_phone_mask": rows[0]["phone_mask"] or None,
            "user_remark": None, "admin_remark": None, "source": "MINIAPP",
            "created_at": order_time, "updated_at": pay_time or order_time,
            "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
        })
        if pay:
            ds.add("payment_record", {
                "id": nid(), "order_id": oid, "order_no": ono, "user_id": uid,
                "out_trade_no": ono, "transaction_id": "4200" + ono[2:] + "1",
                "amount": pay_amount, "pay_type": "WXPAY",
                "status": "REFUNDED" if status == "REFUNDED" else "SUCCESS",
                "trade_state": "SUCCESS", "openid": None, "bank_type": "CFT",
                "notify_id": "notify-" + ono[2:], "callback_content": '{"result_code":"SUCCESS"}',
                "callback_time": pay_time, "created_at": order_time, "updated_at": pay_time,
                "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            })
        else:
            ds.add("payment_record", {
                "id": nid(), "order_id": oid, "order_no": ono, "user_id": uid,
                "out_trade_no": ono, "transaction_id": None, "amount": pay_amount,
                "pay_type": "WXPAY",
                "status": "PENDING" if status == "PENDING_PAY" else "CLOSED",
                "trade_state": "NOTPAY" if status == "PENDING_PAY" else "CLOSED",
                "openid": None, "bank_type": None, "notify_id": None,
                "callback_content": None, "callback_time": None,
                "created_at": order_time, "updated_at": order_time,
                "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
            })

        tickets = []
        if pay and ticket_state:
            for k in range(qty):
                rid = alloc(tt["session_id"], tt["category"], prefer=k % len(rel_ids))
                tid = nid()
                tno = "TK" + order_time.strftime("%Y%m%d") + "%08d" % (uoff + counter["n"])
                tk_expire = (datetime.strptime(sess["end"][:19], "%Y-%m-%d %H:%M:%S")
                             if sess else ev_obj["end"])
                row = {
                    "id": tid, "ticket_no": tno,
                    "qr_token": qr_token(1, tno, "TICKET", int(tk_expire.timestamp())),
                    "qr_version": 1, "user_id": uid, "order_id": oid, "order_item_id": iid,
                    "event_id": ev_obj["id"], "session_id": tt["session_id"] and int(tt["session_id"]),
                    "ticket_type_id": int(tt["id"]), "ticket_type_name": tt["name"],
                    "session_name": sess["name"] if sess else None,
                    "ticket_category": tt["category"],
                    "realname_id": rid, "realname_mask": rel_masks.get(rid),
                    "used_count": 0, "entry_limit": int(tt["entry_limit"]),
                    "status": ticket_state,
                    "void_reason": "REFUND" if ticket_state == "VOIDED" else None,
                    "void_admin_id": None, "void_time": pay_time if ticket_state == "VOIDED" else None,
                    "first_verify_time": None, "used_at": None,
                    "expire_time": tk_expire, "transfer_id": None, "transfer_count": 0,
                    "source": "PURCHASE", "remark": None,
                    "created_at": pay_time, "updated_at": pay_time,
                    "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
                }
                ds.add("ticket", row)
                tickets.append(row)
        return {"id": oid, "no": ono, "amount": pay_amount, "pay_time": pay_time,
                "item": iid, "tickets": tickets, "status": status}

    # 一证一票：同一票种（同场次 + 同类别）每个实名只能一张，
    # 所以按「(场次, 类别) 组合」轮着用票种，避免自己撞自己
    slot = {}

    def next_tt(ev_obj, consume=True):
        for tt in ttypes_of(ev_obj["id"]):
            if "待开售" in tt["name"]:
                continue
            key = (str(tt["session_id"]), tt["category"])
            if not consume:
                return tt          # 未支付订单不出票，不占一证一票槽位
            if slot.get(key, 0) < len(rel_ids):
                slot[key] = slot.get(key, 0) + 1
                return tt
        raise SystemExit("可用票种槽位不足：%s" % ev_obj["title"])

    # 1) 待支付 / 2) 已关闭
    new_order(future_ev, next_tt(future_ev, consume=False), "PENDING_PAY",
              now - timedelta(minutes=8), qty=1, pay=False, ticket_state=None)
    new_order(future_ev, next_tt(future_ev, consume=False), "CLOSED",
              now - timedelta(days=2, hours=3), qty=1, pay=False, ticket_state=None)
    # 3) 已支付（带券抵扣，2 张票）
    o3 = new_order(future_ev, next_tt(future_ev), "PAID", now - timedelta(days=1, hours=5),
                   qty=min(2, len(rel_ids)), discount=3000, ticket_state="UNUSED")
    slot[(str(o3["tickets"][0]["session_id"]), o3["tickets"][0]["ticket_category"])] = \
        slot.get((str(o3["tickets"][0]["session_id"]), o3["tickets"][0]["ticket_category"]), 1) + (len(o3["tickets"]) - 1)
    # 4) 转让中
    o4 = new_order(future_ev, next_tt(future_ev), "PAID", now - timedelta(days=2, hours=8),
                   qty=1, ticket_state="TRANSFERRING")
    # 5) 已转让（转给了别人，票归对方）
    o5 = new_order(future_ev, next_tt(future_ev), "PAID", now - timedelta(days=4, hours=2),
                   qty=1, ticket_state="TRANSFERRED")
    # 6) 已完成 · 已核销
    o6 = new_order(past_ev, next_tt(past_ev), "COMPLETED", past_ev["start"] - timedelta(days=3),
                   qty=1, ticket_state="USED")
    # 7) 已完成 · 未使用已失效
    o7 = new_order(past_ev, next_tt(past_ev), "COMPLETED", past_ev["start"] - timedelta(days=5),
                   qty=1, ticket_state="EXPIRED")
    # 8) 已退款
    o8 = new_order(past_ev, next_tt(past_ev), "REFUNDED", past_ev["start"] - timedelta(days=6),
                   qty=1, ticket_state="VOIDED")
    # 9) 退款处理中（待初审）
    o9 = new_order(future_ev, next_tt(future_ev), "REFUND_APPLYING", now - timedelta(days=3),
                   qty=1, ticket_state="UNUSED")
    # 10) 退款失败待人工
    o10 = new_order(future_ev, next_tt(future_ev), "REFUND_APPLYING", now - timedelta(days=6),
                    qty=1, ticket_state="UNUSED")
    # 11) 今天已入场 / 12) 今天待入场
    o11 = new_order(today_ev, next_tt(today_ev), "PAID", today_ev["start"] - timedelta(days=2),
                    qty=1, ticket_state="USED")
    o12 = new_order(today_ev, next_tt(today_ev), "PAID", now - timedelta(hours=3),
                    qty=1, ticket_state="UNUSED")

    # ---------- 核销记录 ----------
    for o, vt in ((o6, past_ev["start"] + timedelta(hours=2)),
                  (o11, now - timedelta(minutes=25))):
        for t in o["tickets"]:
            ds.add("verify_record", {
                "id": nid(), "ticket_id": t["id"], "ticket_no": t["ticket_no"],
                "user_id": uid, "event_id": t["event_id"], "session_id": t["session_id"],
                "entry_seq": 1, "verify_method": "CAMERA", "verify_channel": "MOBILE",
                "verify_admin_id": 3, "verify_admin_name": "核销员",
                "verify_time": vt, "verify_ip": "192.168.1.88",
                "device_info": "iPhone 15 / iOS 18", "is_revoked": 0,
                "revoke_admin_id": None, "revoke_admin_name": None, "revoke_time": None,
                "revoke_reason": None, "revoke_ip": None, "created_at": vt,
            })
            t["used_count"] = 1
            t["first_verify_time"] = vt
            t["used_at"] = vt

    # ---------- 退款申请 ----------
    def add_refund(o, stage, ev_obj):
        rt = (o["pay_time"] or now) + timedelta(hours=20)
        if rt > now:
            rt = now - timedelta(hours=4)
        submitted = stage in ("REFUNDING", "REFUNDED", "FAILED")
        ds.add("refund_apply", {
            "id": nid(), "refund_no": "RF" + rt.strftime("%Y%m%d") + "%08d" % (uoff + counter["n"]),
            "order_id": o["id"], "order_no": o["no"], "user_id": uid,
            "event_id": ev_obj["id"],
            "apply_amount": o["amount"], "actual_amount": o["amount"] if stage in ("APPROVED", "REFUNDING", "REFUNDED", "FAILED") else None,
            "reason_type": "CHANGE_PLAN", "reason": "行程有变，无法到场",
            "evidence_urls": None, "status": stage,
            "first_reviewer_id": 2 if stage != "APPLIED" else None,
            "first_review_time": (rt + timedelta(hours=3)) if stage != "APPLIED" else None,
            "first_review_opinion": "材料齐全，同意退票" if stage != "APPLIED" else None,
            "final_reviewer_id": 1 if stage in ("APPROVED", "REFUNDING", "REFUNDED", "FAILED") else None,
            "final_review_time": (rt + timedelta(hours=8)) if stage in ("APPROVED", "REFUNDING", "REFUNDED", "FAILED") else None,
            "final_review_opinion": "复核通过，按原路退回" if stage in ("APPROVED", "REFUNDING", "REFUNDED", "FAILED") else None,
            "out_refund_no": ("RFX" + rt.strftime("%Y%m%d") + "%08d" % (uoff + counter["n"])) if submitted else None,
            "wx_refund_id": ("5030" + rt.strftime("%Y%m%d") + "%010d" % (uoff + counter["n"])) if submitted else None,
            "wx_refund_status": {"REFUNDED": "SUCCESS", "REFUNDING": "PROCESSING", "FAILED": "ABNORMAL"}.get(stage),
            "refund_time": (rt + timedelta(days=1)) if stage == "REFUNDED" else None,
            "fail_reason": "微信退款接口返回 SYSTEMERROR，已达最大重试次数，待人工处理" if stage == "FAILED" else None,
            "retry_count": 5 if stage == "FAILED" else 0,
            "stock_rollback": 0, "remark": None,
            "created_at": rt, "updated_at": rt,
            "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
        })

    add_refund(o8, "REFUNDED", past_ev)
    add_refund(o9, "APPLIED", future_ev)
    add_refund(o10, "FAILED", future_ev)

    # ---------- 转让 ----------
    def add_transfer(o, st):
        t = o["tickets"][0]
        init = (o["pay_time"] or now) - timedelta(hours=6)
        rec = {
            "id": nid(), "transfer_no": "TR" + init.strftime("%Y%m%d") + "%08d" % (uoff + counter["n"]),
            "ticket_id": t["id"], "ticket_no": t["ticket_no"], "event_id": t["event_id"],
            "from_user_id": uid, "from_realname_id": t["realname_id"],
            "to_user_id": None, "to_realname_id": None, "to_realname_mask": None,
            "transfer_code": "tc_" + hashlib.md5(("%d" % t["id"]).encode()).hexdigest()[:24],
            "status": st, "expire_time": now + timedelta(days=5),
            "initiate_time": init, "claim_time": None, "remark": None,
            "created_at": init, "updated_at": init,
            "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
        }
        if st == "CLAIMED":
            # 找一个在同场次同票种还没有票的演示用户接收
            cand = query_dicts(
                "SELECT u.id, r.id rid, r.real_name_mask m FROM `user` u "
                "JOIN realname r ON r.user_id = u.id AND r.verify_status = 'VERIFIED' AND r.deleted = 0 "
                "WHERE u.id BETWEEN 3001000000000000000 AND 3001999999999999999 AND u.status = 'NORMAL' "
                "AND NOT EXISTS (SELECT 1 FROM ticket t2 WHERE t2.realname_id = r.id "
                "AND IFNULL(t2.session_id,0) = %d AND t2.ticket_category = '%s') LIMIT 1"
                % (int(t["session_id"] or 0), t["ticket_category"]), ["uid", "rid", "mask"])
            if cand:
                rec["to_user_id"] = int(cand[0]["uid"])
                rec["to_realname_id"] = int(cand[0]["rid"])
                rec["to_realname_mask"] = cand[0]["mask"]
                rec["claim_time"] = init + timedelta(hours=5)
                rec["updated_at"] = rec["claim_time"]
                t["user_id"] = int(cand[0]["uid"])
                t["realname_id"] = int(cand[0]["rid"])
                t["realname_mask"] = cand[0]["mask"]
                t["source"] = "TRANSFER"
                t["remark"] = "官方转让受让所得（BR-TR-003）"
            else:
                rec["status"] = "CANCELLED"
        t["transfer_id"] = rec["id"]
        t["transfer_count"] = 1
        ds.add("transfer_record", rec)

    add_transfer(o4, "PENDING")
    add_transfer(o5, "CLAIMED")

    # ---------- 通行证 + 申证 ----------
    def add_pass_apply(ptype, ev_obj, st):
        rel = rel_ids[0]
        created = now - timedelta(days=6)
        aid = nid()
        ds.add("pass_apply", {
            "id": aid, "apply_no": "PA" + created.strftime("%Y%m%d") + "%08d" % (uoff + counter["n"]),
            "user_id": uid, "pass_type": ptype, "event_id": ev_obj["id"],
            "realname_id": rel, "realname_mask": rel_masks.get(rel),
            "form_data": json.dumps({"cn": nick, "works": "个人作品 12 组"}, ensure_ascii=False),
            "contact_phone_mask": rows[0]["phone_mask"] or None,
            "org_name": "自由 coser", "audit_status": st,
            "auditor_id": 2 if st != "PENDING" else None,
            "auditor_name": "运营" if st != "PENDING" else None,
            "audit_time": (created + timedelta(hours=6)) if st != "PENDING" else None,
            "audit_opinion": ("资质符合，已发放通行证" if st == "APPROVED" else
                              ("作品链接失效，请重新提交" if st == "RETURNED" else None)),
            "return_count": 1 if st == "RETURNED" else 0, "pass_id": None,
            "created_at": created, "updated_at": created,
            "created_by": uid, "updated_by": 2 if st != "PENDING" else uid,
            "version": 0, "deleted": 0,
        })
        return aid

    def add_pass(ptype, ev_obj, st, aid=None, physical=None):
        rel = rel_ids[0]
        pno = "P" + ev_obj["start"].strftime("%Y%m%d") + "%08d" % (uoff + counter["n"])
        vs = ev_obj["start"] - timedelta(days=1)
        ve = ev_obj["end"] + timedelta(hours=2)
        pid = nid()
        ds.add("pass", {
            "id": pid, "pass_no": pno, "user_id": uid, "type": ptype,
            "event_id": ev_obj["id"], "pass_apply_id": aid, "source": "APPLY" if aid else "ADMIN",
            "source_signup_record_id": None,
            "realname_id": rel, "realname_mask": rel_masks.get(rel),
            "org_name": "自由 coser" if aid else None,
            "physical_pass_no": physical, "valid_start": vs, "valid_end": ve,
            "verify_count": 0, "first_verify_time": None, "last_verify_time": None,
            "last_verify_admin_id": None,
            "qr_token": qr_token(1, pno, "PASS", int(ve.timestamp())),
            "qr_version": 1, "status": st, "revoke_reason": None,
            "remark": "实体证，现场凭原件核验" if physical else None,
            "created_at": now - timedelta(days=5), "updated_at": now - timedelta(days=5),
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
        return pid

    aid1 = add_pass_apply("COSER_FREE", future_ev, "APPROVED")
    add_pass("COSER_FREE", future_ev, "UNUSED", aid=aid1)
    add_pass("STAFF", today_ev, "UNUSED", physical="PHY2026%d" % (uid % 100000))
    add_pass("VOLUNTEER", past_ev, "EXPIRED")
    add_pass_apply("OFFICIAL_PHOTOGRAPHER", today_ev, "PENDING")
    add_pass_apply("VOLUNTEER", future_ev, "RETURNED")

    # ---------- 报名 ----------
    items = query_dicts(
        "SELECT id, name, category, event_id, status, checkin_enabled FROM signup_item "
        "WHERE deleted = 0 AND status = 'SIGNING' ORDER BY category DESC, id LIMIT 4",
        ["id", "name", "category", "event_id", "status", "checkin"])
    vol_item = next((i for i in items if i["category"] == "VOLUNTEER"), None)
    norm_item = next((i for i in items if i["category"] != "VOLUNTEER"), None)

    def add_signup(item, st, checked_in=0):
        created = now - timedelta(days=4)
        rid = nid()
        ctime = now - timedelta(minutes=40) if checked_in else None
        ds.add("signup_record", {
            "id": rid, "signup_no": "SG" + created.strftime("%Y%m%d") + "%08d" % (uoff + counter["n"]),
            "signup_item_id": int(item["id"]), "event_id": int(item["event_id"]),
            "user_id": uid, "realname_id": rel_ids[0], "realname_mask": rel_masks.get(rel_ids[0]),
            "form_data": json.dumps({"nickname": nick, "size": "M"}, ensure_ascii=False),
            "status": st, "auditor_id": 2 if st != "PENDING" else None,
            "auditor_name": "运营" if st != "PENDING" else None,
            "audit_time": (created + timedelta(hours=5)) if st != "PENDING" else None,
            "audit_opinion": "资料齐全，通过" if st == "APPROVED" else
                             ("作品集不完整，请补充后再提交" if st == "RETURNED" else None),
            "return_count": 1 if st == "RETURNED" else 0,
            "checked_in": checked_in, "checkin_time": ctime,
            "checkin_admin_id": None, "checkin_type": "SELF" if checked_in else None,
            "notify_status": "SENT" if st != "PENDING" else "NOT_SENT",
            "created_at": created, "updated_at": ctime or created,
            "created_by": uid, "updated_by": uid, "version": 0, "deleted": 0,
        })
        if checked_in:
            ds.add("signup_checkin", {
                "id": nid(), "signup_record_id": rid, "signup_item_id": int(item["id"]),
                "event_id": int(item["event_id"]), "session_id": None, "user_id": uid,
                "checkin_type": "SELF", "checkin_code": None, "checkin_time": ctime,
                "checkin_admin_id": None, "checkin_remark": None, "created_at": ctime,
            })
        return rid

    if norm_item:
        add_signup(norm_item, "APPROVED")
        add_signup(norm_item, "PENDING")
    if vol_item:
        srid = add_signup(vol_item, "APPROVED", checked_in=1)
        vid = nid()
        ds.add("volunteer_profile", {
            "id": vid, "user_id": uid, "realname_id": rel_ids[0],
            "realname_mask": rel_masks.get(rel_ids[0]), "attendance_count": 1,
            "violation_count": 0, "exclusive_qualified": 0, "status": "ACTIVE",
            "blacklist_reason": None, "blacklisted_at": None,
            "first_attendance_time": now - timedelta(minutes=40),
            "last_attendance_time": now - timedelta(minutes=40), "remark": None,
            "created_at": now - timedelta(days=4), "updated_at": now,
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })
        ds.add("volunteer_attendance", {
            "id": nid(), "signup_record_id": srid, "user_id": uid,
            "event_id": int(vol_item["event_id"]), "signup_item_id": int(vol_item["id"]),
            "attended_at": now - timedelta(minutes=40), "source": "CHECKIN_SELF",
            "created_at": now - timedelta(minutes=40), "created_by": uid,
        })

    # ---------- 优惠券（四态）----------
    coupons = query_dicts(
        "SELECT id, coupon_name, coupon_type, discount_amount, max_discount FROM coupon "
        "WHERE deleted = 0 ORDER BY id LIMIT 4",
        ["id", "name", "type", "amount", "max"])
    used_coupon = coupons[0]
    for idx, (st, cp) in enumerate([("USED", used_coupon), ("UNUSED", coupons[1]),
                                    ("EXPIRED", coupons[2 % len(coupons)])]):
        gt = now - timedelta(days=3)
        ds.add("coupon_grant", {
            "id": nid(), "grant_no": "G%d-%d-%d" % (int(cp["id"]), uid, counter["n"]),
            "coupon_id": int(cp["id"]), "coupon_name": cp["name"], "user_id": uid,
            "batch_no": "BATCH-SEEDME", "grant_type": "TARGETED",
            "grant_amount": int(cp["amount"] or cp["max"] or 0), "status": st,
            "grant_time": gt,
            "used_time": o3["pay_time"] if st == "USED" else None,
            "order_id": o3["id"] if st == "USED" else None,
            "used_amount": 3000 if st == "USED" else None,
            "operator_id": 2, "remark": "seed-me 样本",
            "created_at": gt, "updated_at": gt,
            "created_by": 2, "updated_by": 2, "version": 0, "deleted": 0,
        })

    # ---------- 留言 ----------
    ds.add("message", {
        "id": nid(), "event_id": today_ev["id"], "user_id": uid,
        "content": "现场核验很快，扫码加身份证核对，十秒就进去了。给志愿者点赞！",
        "images": None, "hit_sensitive": 0, "sensitive_words": None,
        "intercept_type": "NONE", "status": "VISIBLE", "auditor_id": 2,
        "audit_time": now - timedelta(minutes=20), "audit_opinion": None,
        "report_count": 0, "like_count": 0, "is_top": 0,
        "reply_content": "感谢反馈，已转达现场运营。", "reply_admin_id": 2,
        "reply_time": now - timedelta(minutes=10),
        "publish_ip": "192.168.1.66", "created_at": now - timedelta(hours=1),
        "updated_at": now - timedelta(minutes=10),
        "created_by": uid, "updated_by": 2, "version": 0, "deleted": 0,
    })

    # ---------- 写盘 + 导入 ----------
    written = ds.write(out_dir)
    total = sum(w[1] for w in written)
    print("[seed-me] 生成 %d 张表 / %d 行 → %s" % (len(written), total, out_dir))
    do_apply(out_dir)

    # ---------- 计数器回填（保证全局校验仍然通过）----------
    # 实名冗余标记跟实名表对齐
    run_sql("UPDATE `user` SET realname_verified = IF(EXISTS(SELECT 1 FROM realname r "
            "WHERE r.user_id = %d AND r.verify_status = 'VERIFIED' AND r.deleted = 0), 1, 0) "
            "WHERE id = %d" % (uid, uid))

    # 券计数直接按发放记录重算（增量加法容易算错，重算天生幂等）
    run_sql("UPDATE coupon c SET "
            "issued_count = (SELECT COUNT(*) FROM coupon_grant g WHERE g.coupon_id = c.id AND g.deleted = 0), "
            "used_count = (SELECT COUNT(*) FROM coupon_grant g WHERE g.coupon_id = c.id AND g.status = 'USED' AND g.deleted = 0)")
    # 报名已通过数同理重算
    run_sql("UPDATE signup_item i SET approved_count = "
            "(SELECT COUNT(*) FROM signup_record r WHERE r.signup_item_id = i.id AND r.status = 'APPROVED' AND r.deleted = 0)")
    print("[seed-me] 计数器已回填")
    do_verify()


def main():
    global DB
    ap = argparse.ArgumentParser(description="漫展票务 · 全量示例数据生成器")
    ap.add_argument("--reset", action="store_true", help="先清空业务表（保留系统行）")
    ap.add_argument("--scale", type=int, default=10000, help="用户规模（默认 10000）")
    ap.add_argument("--anchor", type=str, default=None, help="时间锚点 YYYY-MM-DD（默认今天）")
    ap.add_argument("--out", type=str, default=os.path.join(REPO, ".verify-tmp", "gen"),
                    help="分表分片输出目录（临时中间物，不进仓库）")
    ap.add_argument("--bundle", type=str,
                    default=os.path.join(REPO, "docs", "tests", "seed_demo_data.sql"),
                    help="合并后的填充数据 SQL（仓库里唯一的填充 SQL）")
    ap.add_argument("--apply", action="store_true", help="生成后立刻导入（导入的是合并文件）")
    ap.add_argument("--verify", action="store_true", help="只跑一致性校验")
    ap.add_argument("--stats", action="store_true", help="只打印各表行数")
    ap.add_argument("--seed", type=int, default=20261023, help="随机种子")
    ap.add_argument("--db", type=str, default=DB, help="目标库（自测时可指向临时库）")
    ap.add_argument("--seed-me", type=str, default=None,
                    help="把「全状态样本」铺到指定昵称或 user_id 的真实账号（不清库）")
    args = ap.parse_args()

    DB = args.db
    COUNTS.update({
        "msg": max(120, int(args.scale * 0.08)),
        "coupon": max(300, int(args.scale * 0.30)),
        "oplog": max(1500, int(args.scale * 1.20)),
        "loginlog": max(120, int(args.scale * 0.08)),
    })

    if args.seed_me:
        seed_me(args.seed_me, os.path.join(REPO, ".verify-tmp", "seedme"))
        return
    if args.verify:
        sys.exit(1 if do_verify() else 0)
    if args.stats:
        do_stats()
        return

    anchor_day = datetime.strptime(args.anchor, "%Y-%m-%d") if args.anchor else datetime.now()
    anchor = anchor_day.replace(hour=0, minute=0, second=0, microsecond=0)
    now = datetime.now().replace(microsecond=0)
    if anchor.date() != now.date():
        # 指定历史/未来锚点时，「现在」退化为锚点当天 09:20，保证生成结果可复现
        now = anchor.replace(hour=9, minute=20)

    print("=" * 66)
    print("漫展票务 · 示例数据生成   scale=%d  anchor=%s  now=%s" % (
        args.scale, anchor.strftime("%Y-%m-%d"), now.strftime("%Y-%m-%d %H:%M")))
    print("=" * 66)

    schema = fetch_schema()
    fk = Faker(args.seed)
    ds = Dataset(schema)

    t0 = time.time()
    events, sessions, ttypes = build_catalog(anchor, now)
    print("[1/7] 活动剧本：%d 个活动 / %d 个场次 / %d 个票种" % (len(events), len(sessions), len(ttypes)))

    users, rels_by_user, all_rel = build_users(fk, ds, args.scale, anchor, now)
    print("[2/7] 用户：%d 人 / 实名 %d 条（加密耗时 %.1fs）" % (
        len(users), len(all_rel), time.time() - t0))

    trade = build_orders(fk, ds, users, rels_by_user, all_rel, events, sessions, ttypes,
                         anchor, now, args.scale)
    print("[3/7] 交易：订单 %d / 明细 %d / 票券 %d / 核销 %d / 退款 %d / 转让 %d" % (
        len(trade["orders"]), len(trade["items"]), len(trade["tickets"]),
        len(trade["verify"]), len(trade["refund"]), len(trade["transfer"])))

    build_event_assets(ds, fk, events, sessions, ttypes, anchor, now)
    build_banner_notice_cms(ds, fk, events, anchor, now)
    build_carts(ds, fk, users, ttypes, anchor, now)
    print("[4/7] 活动附属：图集 %d / 轮播 6 / 公告 8 / CMS 12 / 购物车 %d" % (
        len(ds.rows["event_image"]), len(ds.rows["cart"])))

    sv = build_signup_volunteer_pass(ds, fk, users, rels_by_user, all_rel, events, anchor, now)
    print("[5/7] 报名/志愿者/通行证：项目 %d / 报名 %d / 档案 %d / 申证 %d / 通行证 %d" % (
        len(sv["items"]), len(sv["records"]), len(ds.rows["volunteer_profile"]),
        len(sv["pass_apply"]), len(sv["pass"])))

    words = [(w.split("\t")[0], w.split("\t")[1] if "\t" in w else "")
             for w in run_sql("SELECT word, level FROM sensitive_word WHERE deleted = 0 LIMIT 40").splitlines()]
    build_messages(ds, fk, users, events, anchor, now, words)
    build_marketing(ds, fk, users, trade["coupon_orders"], events, anchor, now)
    build_admin_and_logs(ds, fk, trade["orders"], trade["tickets"], trade["refund"],
                         trade["verify"], anchor, now)
    print("[6/7] 内容/营销/日志：留言 %d / 券 %d / 码 %d / 操作日志 %d" % (
        len(ds.rows["message"]), len(ds.rows["coupon_grant"]),
        len(ds.rows["redeem_code"]), len(ds.rows["admin_operation_log"])))

    if args.reset:
        do_reset()

    written = ds.write(args.out)
    target, rows, size = write_bundle(args.out, args.bundle, written, args.scale, anchor, now)
    print("[7/7] 临时分片 %d 个 → 合并为 %s（%d 行 / %.1f MB）" % (
        len(written), os.path.relpath(target, REPO), rows, size / 1024 / 1024))

    if args.apply:
        t0 = time.time()
        run_file(target)
        print("[apply] %s / %.1f 秒" % (os.path.basename(target), time.time() - t0))
        bad = do_verify()
        do_stats()
        if bad:
            sys.exit(1)   # 让一键脚本能靠退出码判断成败


if __name__ == "__main__":
    main()
