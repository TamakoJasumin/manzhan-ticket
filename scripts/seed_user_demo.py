# -*- coding: utf-8 -*-
"""把演示账号的「全状态」数据**克隆**到指定用户账号，供小程序逐功能验收。

## 为什么需要它
`docs/tests/seed.sql` 把演示数据铺在 20 个 `oDEMOmanzhan_*` 账号上，状态还分散：
A 有「退款处理中」、B 有「已关闭」、C 有「已退回」…… 而小程序登录拿到的是
**你自己的 openid**，于是每个列表页都是空的。

本脚本按「一个状态至少一条」挑样本，整单克隆到目标账号：
订单 → 明细 → 票券 → 支付流水 → 退款申请 → 券 → 通行证 → 报名 → 转让 → 志愿者 → 购物车 → 留言。

## 为什么复制而不是 UPDATE user_id
直接改 `user_id` 会把演示账号搬空，且再跑 `seed.sql` 会主键冲突。复制一份给目标用户，
演示账号原样保留，脚本可重复执行（每次发新号）。

## 实现要点
- 新主键从 `5e18` 起发号（现有最大 id ≈9.04e17，BIGINT 上限 9.22e18）；
  外键一律按「旧 id → 新 id」映射重写，不用偏移量（实名会去重，偏移不成立）。
- 唯一串（订单号/票号/券号/报名号/证号/转让码）统一加 `K` 后缀，长度都在列宽内；
  `qr_token` 追加后缀仍唯一，核销端按库内值比对——签名只防伪造、不校验自身格式。
- `ticket.dedup_key` 是 GENERATED 列，不能出现在 INSERT 列表里。
- 实名按 `id_card_hash` 去重，否则撞 `uk_realname_user_id_card`。

用法：
    python scripts/seed_user_demo.py --target 风
    python scripts/seed_user_demo.py --target 2110996857801744386 --dry-run
"""
import argparse
import os
import subprocess
import xml.etree.ElementTree as ET

MYSQL = r'C:\Program Files\MariaDB 12.1\bin\mysql.exe'
DB = 'manzhan_ticket'
REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

ID_BASE = 5000000000000000000
DEMO_LO, DEMO_HI = 9010000000000000000, 9010000000000000099
DEMO = 'user_id between %d and %d' % (DEMO_LO, DEMO_HI)


def _run(sql, xml=False):
    cmd = [MYSQL, '-uroot', '-proot', '-D', DB, '--default-character-set=utf8mb4']
    if xml:
        cmd.append('--xml')
    cmd += ['-e', sql]
    r = subprocess.run(cmd, capture_output=True, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(r.stderr.decode('utf-8', 'replace')[:800])
    return r.stdout.decode('utf-8', 'replace')


def q(sql):
    root = ET.fromstring(_run(sql, xml=True))
    rows = []
    for row in root.findall('row'):
        rec = {}
        for f in row.findall('field'):
            is_null = (f.get('xsi:nil') == 'true'
                       or f.get('{http://www.w3.org/2001/XMLSchema-instance}nil') == 'true')
            rec[f.get('name')] = None if is_null else (f.text or '')
        rows.append(rec)
    return rows


_COL_CACHE = {}


NUMERIC_PREFIX = ('bigint', 'int', 'tinyint', 'smallint', 'decimal', 'double', 'float')


def columns(table):
    """返回 [(列名, 是否数字)]，已剔除 GENERATED 列。"""
    if table not in _COL_CACHE:
        rows = q("select column_name c, extra e, data_type d from information_schema.columns "
                 "where table_schema='%s' and table_name='%s' order by ordinal_position" % (DB, table))
        _COL_CACHE[table] = [(r['c'], (r['d'] or '').lower().startswith(NUMERIC_PREFIX))
                             for r in rows if 'GENERATED' not in (r['e'] or '').upper()]
    return _COL_CACHE[table]


def esc(v):
    if v is None:
        return 'NULL'
    return "'" + str(v).replace('\\', '\\\\').replace("'", "''") + "'"


class Ids(object):
    def __init__(self):
        self.n = ID_BASE

    def next(self):
        self.n += 1
        return self.n


IDS = Ids()


def sfx(v):
    """唯一串加 K 后缀；NULL 保持 NULL。

    ⚠️ 不能按「列宽 32」截断：`qr_token` 是 120+ 的签名串，截断后所有票会共用同一前缀。
    只在真的超长（>159）时把末位换成 K，保证仍然唯一。
    """
    if v is None or v == '':
        return v
    s = str(v)
    if len(s) + 1 <= 159:
        return s + 'K'
    return s[:158] + 'K'


def emit(out, table, rows):
    """rows 已是「最终值」字典（key = 列名）→ 生成 INSERT。"""
    if not rows:
        return 0
    meta = columns(table)
    cols = [c for c, _ in meta if c in rows[0]]
    numeric = {c for c, is_num in meta if is_num}
    tuples = []
    for r in rows:
        vals = []
        for c in cols:
            v = r.get(c)
            if v == '' and c in numeric:
                v = None
            vals.append(esc(v))
        tuples.append('(' + ','.join(vals) + ')')
    out.append('INSERT INTO `%s` (%s) VALUES\n%s;\n'
               % (table, ','.join('`%s`' % c for c in cols), ',\n'.join(tuples)))
    return len(rows)


def copy(src, **over):
    row = dict(src)
    row.update(over)
    return row


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--target', required=True, help='目标用户 id 或昵称')
    ap.add_argument('--dry-run', action='store_true')
    args = ap.parse_args()

    t = args.target.strip()
    users = q("select id, nickname from user where %s limit 1"
              % (('id=%s' % t) if t.isdigit() else ('nickname=%s' % esc(t))))
    if not users:
        raise SystemExit('找不到用户：' + t)
    TARGET = int(users[0]['id'])
    print('目标用户：%s（%s）' % (users[0]['nickname'], TARGET))

    out = []

    # ---------- 1. 挑订单：六种订单态 + 含六种票券态的订单 ----------
    order_ids = set()
    for st in ['PENDING_PAY', 'PAID', 'COMPLETED', 'CLOSED', 'REFUND_APPLYING', 'REFUNDED']:
        r = q("select id from `order` where status='%s' and %s order by id limit 1" % (st, DEMO))
        if r:
            order_ids.add(int(r[0]['id']))
    for st in ['UNUSED', 'USED', 'EXPIRED', 'TRANSFERRING', 'TRANSFERRED', 'VOIDED']:
        r = q("select order_id from ticket where status='%s' and %s order by id limit 1" % (st, DEMO))
        if r:
            order_ids.add(int(r[0]['order_id']))
    orders = q("select * from `order` where id in (%s) order by id"
               % ','.join(map(str, sorted(order_ids))))
    print('订单样本：%d 单（%s）' % (len(orders), ','.join(sorted({o['status'] for o in orders}))))

    # ---------- 2. 实名（按 id_card_hash 去重，跳过目标已有） ----------
    rn_map, rn_rows, seen = {}, [], set()
    tgt_hashes = {r['id_card_hash'] for r in q("select id_card_hash from realname where user_id=%d" % TARGET)}
    fallback = q("select id from realname where user_id=%d order by id limit 1" % TARGET)
    fallback_id = int(fallback[0]['id']) if fallback else None

    for o in orders:
        for tk in q("select realname_id from ticket where order_id=%s" % o['id']):
            rid = int(tk['realname_id'])
            if rid in rn_map:
                continue
            src = q("select * from realname where id=%d" % rid)
            if not src or src[0]['id_card_hash'] in seen or src[0]['id_card_hash'] in tgt_hashes:
                if fallback_id:
                    rn_map[rid] = fallback_id
                continue
            s = src[0]
            seen.add(s['id_card_hash'])
            new_id = IDS.next()
            rn_map[rid] = new_id
            rn_rows.append(copy(s, id=str(new_id), user_id=str(TARGET),
                                is_default='0', created_by=str(TARGET), updated_by=str(TARGET)))
    if rn_rows:
        print('实名：+%d' % emit(out, 'realname', rn_rows))

    # ---------- 3. 订单 / 明细 / 票券 / 支付 / 退款 ----------
    order_map, order_no_map, order_rows = {}, {}, []
    for o in orders:
        new_id = IDS.next()
        order_map[int(o['id'])] = new_id
        order_no_map[o['order_no']] = sfx(o['order_no'])
        order_rows.append(copy(o, id=str(new_id), user_id=str(TARGET),
                               order_no=order_no_map[o['order_no']],
                               created_by=str(TARGET), updated_by=str(TARGET)))
    print('订单：+%d' % emit(out, 'order', order_rows))

    item_map, item_rows = {}, []
    for o in orders:
        for it in q("select * from order_item where order_id=%s" % o['id']):
            new_id = IDS.next()
            item_map[int(it['id'])] = new_id
            item_rows.append(copy(it, id=str(new_id), order_id=str(order_map[int(o['id'])]),
                                  order_no=order_no_map[o['order_no']], user_id=str(TARGET)))
    if item_rows:
        print('订单明细：+%d' % emit(out, 'order_item', item_rows))

    ticket_map, ticket_rows = {}, []
    for o in orders:
        for tk in q("select * from ticket where order_id=%s order by id" % o['id']):
            new_id = IDS.next()
            ticket_map[int(tk['id'])] = new_id
            ticket_rows.append(copy(
                tk, id=str(new_id), ticket_no=sfx(tk['ticket_no']), qr_token=sfx(tk['qr_token']),
                order_id=str(order_map[int(o['id'])]),
                order_item_id=str(item_map.get(int(tk['order_item_id']), int(tk['order_item_id']))),
                user_id=str(TARGET),
                realname_id=str(rn_map.get(int(tk['realname_id']), int(tk['realname_id']))),
                transfer_id=None, created_by=str(TARGET), updated_by=str(TARGET)))
    if ticket_rows:
        print('票券：+%d' % emit(out, 'ticket', ticket_rows))

    pay_rows = []
    for o in orders:
        for p in q("select * from payment_record where order_id=%s" % o['id']):
            pay_rows.append(copy(p, id=str(IDS.next()), order_id=str(order_map[int(o['id'])]),
                                 order_no=order_no_map[o['order_no']], user_id=str(TARGET),
                                 out_trade_no=sfx(p['out_trade_no']),
                                 transaction_id=sfx(p['transaction_id'])))
    if pay_rows:
        print('支付流水：+%d' % emit(out, 'payment_record', pay_rows))

    rf_rows = []
    for o in orders:
        for rf in q("select * from refund_apply where order_id=%s" % o['id']):
            rf_rows.append(copy(rf, id=str(IDS.next()), refund_no=sfx(rf['refund_no']),
                                order_id=str(order_map[int(o['id'])]),
                                order_no=order_no_map[o['order_no']], user_id=str(TARGET),
                                ticket_ids=None))
    if rf_rows:
        print('退款申请：+%d' % emit(out, 'refund_apply', rf_rows))

    # ---------- 4. 优惠券（四态各一） ----------
    cg_rows = []
    for st in ['UNUSED', 'USED', 'EXPIRED', 'VOIDED']:
        for c in q("select * from coupon_grant where status='%s' and %s and user_id is not null "
                   "order by id limit 1" % (st, DEMO)):
            oid = int(c['order_id']) if c['order_id'] else None
            cg_rows.append(copy(c, id=str(IDS.next()), grant_no=sfx(c['grant_no']),
                                user_id=str(TARGET),
                                order_id=str(order_map[oid]) if oid in order_map else None))
    if cg_rows:
        print('优惠券：+%d' % emit(out, 'coupon_grant', cg_rows))

    # ---------- 5. 通行证（六类）+ 申请（四态） ----------
    pass_map, pass_rows = {}, []
    for ty in ['STAFF', 'VOLUNTEER', 'COSER_FREE', 'OFFICIAL_PHOTOGRAPHER', 'PRESS', 'GUEST']:
        for p in q("select * from pass where type='%s' and %s order by id limit 1" % (ty, DEMO)):
            new_id = IDS.next()
            pass_map[int(p['id'])] = new_id
            pass_rows.append(copy(p, id=str(new_id), pass_no=sfx(p['pass_no']),
                                  physical_pass_no=sfx(p['physical_pass_no']),
                                  user_id=str(TARGET),
                                  # 证是「发给我」的：持证人直接用目标用户自己的实名
                                  realname_id=str(fallback_id) if fallback_id else None,
                                  pass_apply_id=None))
    if pass_rows:
        print('通行证：+%d' % emit(out, 'pass', pass_rows))

    pa_rows = []
    for st in ['PENDING', 'APPROVED', 'RETURNED', 'REJECTED']:
        for a in q("select * from pass_apply where audit_status='%s' and %s order by id limit 1" % (st, DEMO)):
            pid = int(a['pass_id']) if a['pass_id'] else None
            pa_rows.append(copy(a, id=str(IDS.next()), apply_no=sfx(a['apply_no']),
                                user_id=str(TARGET),
                                realname_id=str(fallback_id) if fallback_id else None,
                                pass_id=str(pass_map[pid]) if pid in pass_map else None))
    if pa_rows:
        print('通行证申请：+%d' % emit(out, 'pass_apply', pa_rows))

    # ---------- 6. 转让记录（只克隆指向已克隆票券的） ----------
    tr_by_ticket, tr_rows = {}, []
    for old_tk in ticket_map:
        for tr in q("select * from transfer_record where ticket_id=%d order by id" % old_tk):
            new_id = IDS.next()
            # 一张票可能有多条转让历史，只把「最新一条」挂回 ticket.transfer_id
            tr_by_ticket[ticket_map[old_tk]] = new_id
            tr_rows.append(copy(tr, id=str(new_id), transfer_no=sfx(tr['transfer_no']),
                                transfer_code=sfx(tr['transfer_code']),
                                ticket_id=str(ticket_map[old_tk]),
                                from_user_id=str(TARGET),
                                to_user_id=str(TARGET) if tr['to_user_id'] else None,
                                from_realname_id=str(fallback_id) if fallback_id else None,
                                to_realname_id=None))
    if tr_rows:
        print('转让记录：+%d' % emit(out, 'transfer_record', tr_rows))
    # 票券上的 transfer_id 回填（克隆时清空过，避免指向旧库记录）
    for new_tk, new_tr in tr_by_ticket.items():
        out.append("UPDATE `ticket` SET transfer_id=%d WHERE id=%d;" % (new_tr, new_tk))

    # ---------- 7. 报名（四态 + 签到/材料）+ 志愿者 ----------
    sg_map, sg_rows = {}, []
    for st in ['PENDING', 'APPROVED', 'RETURNED', 'REJECTED']:
        for s in q("select * from signup_record where status='%s' and %s order by id limit 1" % (st, DEMO)):
            new_id = IDS.next()
            sg_map[int(s['id'])] = new_id
            sg_rows.append(copy(s, id=str(new_id), signup_no=sfx(s['signup_no']), user_id=str(TARGET),
                                realname_id=str(fallback_id) if fallback_id else None))
    if sg_rows:
        print('报名记录：+%d' % emit(out, 'signup_record', sg_rows))
        for table in ['signup_checkin', 'signup_material']:
            rows = []
            for old in sg_map:
                for r in q("select * from %s where signup_record_id=%d" % (table, old)):
                    rows.append(copy(r, id=str(IDS.next()), signup_record_id=str(sg_map[old]),
                                     user_id=str(TARGET)))
            if rows:
                print('  %s：+%d' % (table, emit(out, table, rows)))

    vol = q("select * from volunteer_profile where %s and status='ACTIVE' order by id limit 1" % DEMO)
    if vol:
        v = vol[0]
        print('志愿者档案：+%d' % emit(out, 'volunteer_profile', [copy(
            v, id=str(IDS.next()), user_id=str(TARGET),
            realname_id=str(fallback_id) if fallback_id else None)]))
    att = []
    for old in sg_map:
        for a in q("select * from volunteer_attendance where signup_record_id=%d" % old):
            att.append(copy(a, id=str(IDS.next()), signup_record_id=str(sg_map[old]),
                            user_id=str(TARGET)))
    if att:
        print('志愿出勤：+%d' % emit(out, 'volunteer_attendance', att))

    # ---------- 8. 购物车（避开目标已存在的同活动） ----------
    exist_ev = {r['event_id'] for r in q("select event_id from cart where user_id=%d" % TARGET)}
    cart = q("select * from cart where %s and event_id not in (%s) order by id limit 1"
             % (DEMO, ','.join(exist_ev) if exist_ev else '0'))
    if cart:
        c = cart[0]
        new_cart = IDS.next()
        print('购物车：+%d' % emit(out, 'cart', [copy(c, id=str(new_cart), user_id=str(TARGET))]))
        items = [copy(it, id=str(IDS.next()), cart_id=str(new_cart), user_id=str(TARGET))
                 for it in q("select * from cart_item where cart_id=%s" % c['id'])]
        if items:
            print('  购物车行：+%d' % emit(out, 'cart_item', items))

    # ---------- 9. 留言板 ----------
    # is_top 有唯一键 uk_message_top（同一活动只允许一条置顶），克隆时一律降为非置顶
    msgs = [copy(m, id=str(IDS.next()), user_id=str(TARGET), is_top='0', is_top_flag='0')
            for m in q("select * from message where %s and status='VISIBLE' order by id limit 3" % DEMO)]
    if msgs:
        print('留言：+%d' % emit(out, 'message', msgs))

    if not out:
        raise SystemExit('没有可克隆的数据')

    sql_text = ('-- 由 scripts/seed_user_demo.py 生成（目标用户 %d）\n'
                'SET NAMES utf8mb4;\nSTART TRANSACTION;\n%s\nCOMMIT;\n' % (TARGET, '\n'.join(out)))
    path = os.path.join(REPO, 'docs', 'tests', 'seed-user-%d.sql' % TARGET)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(sql_text)
    print('SQL 已生成：%s（%d 段）' % (path, len(out)))

    if args.dry_run:
        print('dry-run：不执行')
        return
    r = subprocess.run([MYSQL, '-uroot', '-proot', '-D', DB, '--default-character-set=utf8mb4'],
                       input=sql_text.encode('utf-8'), capture_output=True, timeout=300)
    if r.returncode != 0:
        raise SystemExit('执行失败：' + r.stderr.decode('utf-8', 'replace')[:1500])
    print('执行完成')


if __name__ == '__main__':
    main()
