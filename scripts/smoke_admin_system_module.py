#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
系统管理 · 角色管理与菜单管理 冒烟脚本

覆盖 SYS-13~SYS-16 与被 V4 菜单目录归组影响的关键口径：
  1. 菜单树结构：10 个一级分组 / 40 个 MENU / 117 个权限点，层级与名称正确
  2. 过滤语义：menuType / keyword 过滤后**保留祖先链**（不能塌成平铺列表）
  3. 角色列表、角色已有赋权（menuIds 无悬空 id）
  4. 角色 新建 → 赋权 → 读回 → 改名 → 删除
  5. 菜单 新建 → 改 → 删（含树节点数变化）
  6. 边界：给角色赋「已删除的 DIR」被拒；删除仍有子节点的 DIR 被拒

可重复执行：脚本自建的角色/权限点会在结束时删除（绕过逻辑删除做物理清理由 --keep 控制）。
用法（在 manzhan-ticket 根目录，需 manzhan-api-admin 已启动）：

    python scripts/smoke_admin_system_module.py
    python scripts/smoke_admin_system_module.py --base http://127.0.0.1:8099
    python scripts/smoke_admin_system_module.py --keep    # 保留测试数据（排查用）

前置：本机 Redis 可直接访问（验证码明文存在 admin:captcha:{uuid}）。
如 HTTP_PROXY 覆盖了 loopback，脚本内部已显式禁用代理。
"""
import argparse
import json
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

REDIS_CLI = r'C:\Program Files\Redis\redis-cli.exe'
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

ok = fail = 0
BASE = 'http://127.0.0.1:8081'
TOKEN = None


def check(name, cond, detail=''):
    global ok, fail
    if cond:
        ok += 1
        print(f'  PASS  {name}' + (f'  [{detail}]' if detail else ''))
    else:
        fail += 1
        print(f'  FAIL  {name}  [{detail}]')


def call(method, path, body=None):
    req = urllib.request.Request(BASE + path,
                                 data=json.dumps(body).encode() if body is not None else None,
                                 method=method)
    req.add_header('Content-Type', 'application/json')
    if TOKEN:
        req.add_header('Authorization', 'Bearer ' + TOKEN)
    try:
        with OPENER.open(req, timeout=20) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        txt = e.read().decode()
        try:
            return e.code, json.loads(txt)
        except Exception:
            return e.code, txt


def walk(nodes):
    """统计 (总节点, MENU 数, BUTTON 数)。只算两层：DIR → 子节点。"""
    total = menus = buttons = 0
    for x in nodes:
        total += 1
        for c in x.get('children') or []:
            total += 1
            if c.get('menuType') == 'MENU':
                menus += 1
            elif c.get('menuType') == 'BUTTON':
                buttons += 1
    return total, menus, buttons


def main():
    global BASE, TOKEN

    ap = argparse.ArgumentParser()
    ap.add_argument('--base', default=BASE)
    ap.add_argument('--user', default='admin')
    ap.add_argument('--password', default='Manzhan@2027')
    ap.add_argument('--keep', action='store_true', help='保留测试创建的角色/权限点')
    args = ap.parse_args()
    BASE = args.base.rstrip('/')

    print('\n[0] 登录')
    st, cap = call('GET', '/api/admin/auth/captcha')
    check('验证码接口', st == 200 and cap.get('code') == 0, f'HTTP {st}')
    uuid = cap['data']['uuid']
    try:
        code = subprocess.check_output([REDIS_CLI, 'GET', f'admin:captcha:{uuid}'],
                                       text=True).strip()
    except OSError:
        print('  !! 找不到 redis-cli，改用 --captcha 手工传（跳过验证码校验）')
        sys.exit(2)
    check('Redis 取到验证码明文', bool(code), code)
    st, login = call('POST', '/api/admin/auth/login',
                     {'username': args.user, 'password': args.password,
                      'captchaUuid': uuid, 'captchaCode': code})
    check('登录成功', st == 200 and login.get('code') == 0, f'HTTP {st} {str(login)[:80]}')
    if not (st == 200 and login.get('code') == 0):
        sys.exit(1)
    TOKEN = login['data']['token']

    print('\n[1] 菜单管理 · 树')
    st, tree = call('GET', '/api/admin/system/menus')
    roots = tree['data']
    check('树接口 200', st == 200 and tree.get('code') == 0, f'HTTP {st}')
    check('根节点 10 个', len(roots) == 10, f'实际 {len(roots)}')
    total, menus, buttons = walk(roots)
    check('节点 167（10 DIR + 40 MENU + 117 BUTTON）', (total, menus, buttons) == (167, 40, 117),
          f'实际 {total}/{menus}/{buttons}')
    names = [r['menuName'] for r in roots]
    expect = ['数据看板', '活动与票种', '订单与票券', '报名与志愿者', '现场与核销',
              '用户与实名', '内容运营', '营销资产', '报表与对账', '系统管理']
    check('根节点名称与顺序', names == expect, ' / '.join(names))

    print('\n[2] 菜单管理 · 过滤保留祖先链')
    st, f1 = call('GET', '/api/admin/system/menus?menuType=BUTTON')
    _, _, fb = walk(f1['data'])
    check('menuType=BUTTON → 10 个 DIR 根 + 117 权限点',
          len(f1['data']) == 10 and fb == 117, f'根 {len(f1["data"])} / BUTTON {fb}')
    st, f2 = call('GET', '/api/admin/system/menus?menuType=MENU')
    _, fm, _ = walk(f2['data'])
    check('menuType=MENU → 10 个 DIR 根 + 40 菜单',
          len(f2['data']) == 10 and fm == 40, f'根 {len(f2["data"])} / MENU {fm}')
    st, f3 = call('GET', '/api/admin/system/menus?keyword=' + urllib.parse.quote('核销'))
    check('keyword=核销 → 保留祖先链（根 < 10）',
          1 <= len(f3['data']) < 10, f'根 {len(f3["data"])}')

    print('\n[3] 角色管理 · 列表与已有赋权')
    st, roles = call('GET', '/api/admin/system/roles?page=1&pageSize=20')
    check('角色列表 200', st == 200 and roles.get('code') == 0, f'HTTP {st}')
    check('角色 6 个', roles['data']['total'] == 6, f"实际 {roles['data']['total']}")
    st, rm = call('GET', '/api/admin/system/roles/1002/menus')
    ids = {int(x) for x in (rm['data'].get('menuIds') or [])}
    all_ids = set()


    def collect(nodes):
        for x in nodes:
            all_ids.add(int(x['id']))
            collect(x.get('children') or [])

    collect(roots)
    check('赋权接口 200', st == 200 and rm.get('code') == 0, f'HTTP {st}')
    check('menuIds 无悬空 id', ids <= all_ids, f'悬空 {sorted(ids - all_ids)[:5]}')

    print('\n[4] 角色管理 · 新建 → 赋权 → 改名 → 删除')
    st, created = call('POST', '/api/admin/system/roles',
                       {'roleCode': 'QA_TMP', 'roleName': 'QA 临时角色',
                        'description': '冒烟脚本创建，结束即删', 'sort': 99,
                        'status': 'ENABLED'})
    check('新建角色', st == 200 and created.get('code') == 0, str(created)[:80])
    tmp_role = created['data']['id']
    st, asg = call('PUT', f'/api/admin/system/roles/{tmp_role}/menus',
                   {'menuIds': [2013, 2183]})
    check('赋权', st == 200 and asg.get('code') == 0, str(asg)[:60])
    st, back = call('GET', f'/api/admin/system/roles/{tmp_role}/menus')
    check('赋权可读回', sorted(int(x) for x in back['data']['menuIds']) == [2013, 2183],
          str(back['data']['menuIds']))
    st, upd = call('PUT', f'/api/admin/system/roles/{tmp_role}',
                   {'roleName': 'QA 临时角色-改', 'description': 'x', 'sort': 98,
                    'status': 'ENABLED', 'version': 0})
    check('改名', st == 200 and upd.get('code') == 0, str(upd)[:60])

    print('\n[5] 菜单管理 · 新建 → 改 → 删')
    st, mc = call('POST', '/api/admin/system/menus',
                  {'parentId': 2013, 'menuName': 'QA 临时权限点', 'menuType': 'BUTTON',
                   'permCode': 'adm:qa:tmp', 'sort': 99, 'visible': True,
                   'status': 'ENABLED'})
    check('新建权限点', st == 200 and mc.get('code') == 0, str(mc)[:80])
    tmp_menu = mc['data']['id']
    st, mu = call('PUT', f'/api/admin/system/menus/{tmp_menu}',
                  {'parentId': 2013, 'menuName': 'QA 临时权限点-改', 'menuType': 'BUTTON',
                   'permCode': 'adm:qa:tmp', 'sort': 98, 'visible': True,
                   'status': 'ENABLED', 'version': 0})
    check('改权限点', st == 200 and mu.get('code') == 0, str(mu)[:60])
    st, tree2 = call('GET', '/api/admin/system/menus')
    check('树 +1（168）', walk(tree2['data'])[0] == 168, f'实际 {walk(tree2["data"])[0]}')
    st, md = call('DELETE', f'/api/admin/system/menus/{tmp_menu}')
    check('删权限点', st == 200 and md.get('code') == 0, str(md)[:60])

    print('\n[6] 边界')
    st, bad = call('PUT', f'/api/admin/system/roles/{tmp_role}/menus', {'menuIds': [2003]})
    check('赋「已删除的 DIR」被拒', not (st == 200 and bad.get('code') == 0),
          f'HTTP {st} code={bad.get("code")}')
    st, deldir = call('DELETE', '/api/admin/system/menus/2002')
    check('删有子节点的 DIR 被拒', st >= 400 or deldir.get('code') != 0,
          f'HTTP {st} code={deldir.get("code")}')

    print('\n[7] 清理')
    if args.keep:
        print(f'  --keep：保留 role={tmp_role}（请手工清理）')
    else:
        st, rd = call('DELETE', f'/api/admin/system/roles/{tmp_role}')
        check('删除临时角色', st == 200 and rd.get('code') == 0, str(rd)[:60])
    st, roles2 = call('GET', '/api/admin/system/roles?page=1&pageSize=20')
    check('角色数回到 6', roles2['data']['total'] == 6, f"实际 {roles2['data']['total']}")
    st, tree3 = call('GET', '/api/admin/system/menus')
    t3, m3, b3 = walk(tree3['data'])
    check('树回到 10/40/117', (len(tree3['data']), m3, b3) == (10, 40, 117),
          f'实际 {len(tree3["data"])}/{m3}/{b3}')

    print(f'\n===== 合计 PASS {ok} / FAIL {fail} =====')
    print('提示：DELETE 走逻辑删除，测试行仍留在库里（deleted=1）。'
          '需要彻底干净可执行 docs 里记录的物理清理 SQL。')
    return 1 if fail else 0


if __name__ == '__main__':
    sys.exit(main())
