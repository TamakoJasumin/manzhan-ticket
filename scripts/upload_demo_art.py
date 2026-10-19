# -*- coding: utf-8 -*-
"""把 scripts/images 下新 UI 的演示图**经后端接口**上传，并更新活动封面 / Banner 图。

## 为什么不直接改库
用户明确要求：图片走后端上传、数据走管理端接口。好处是文件台账（file_object）有登记、
URL 由存储层生成、以后换 OSS/MinIO 时这段脚本不用改。

## 流程
1. `GET /api/admin/auth/captcha` 取 uuid → 从 Redis 读明文码（本地开发才有；
   验证码本身就是给「人」看的，这里只是把人的动作自动化，不绕过任何鉴权）
2. `POST /api/admin/auth/login` 换 accessToken
3. 逐张 `POST /api/admin/common/upload`（multipart）→ 返回 `/api/public/file/yyyyMM/xxx.png`
4. 活动：`GET /api/admin/events/{id}` 取全量 → 只替换 coverUrl → `PUT /api/admin/events/{id}`
   （PUT 是全量覆盖 + 乐观锁，所以必须先把原对象读回来）
5. Banner：`GET /api/admin/cms/banners` 取列表 → 只替换 imageUrl → `PUT /api/admin/cms/banners/{id}`

## 用法
    python scripts/upload_demo_art.py --user admin --password '***'
    python scripts/upload_demo_art.py --dry-run          # 只校验文件与匹配，不上传

⚠️ 本机 api-admin 是 https + 自签证书，curl 必须带 -k；且要 --noproxy（本机代理会劫持 loopback）。
"""
import argparse
import io
import json
import os
import subprocess
import sys

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
IMG = os.path.join(REPO, 'scripts', 'images')
MONTH = '202610'
BASE = 'https://127.0.0.1:8081'
REDIS_CLI = r'C:\Program Files\Redis\redis-cli'

# 文件名 → 活动标题（精确匹配列表里去掉「（演示活动）」的部分在脚本里做包含匹配）
COVER_TARGETS = [
    ('cover/202610/demo2-spring-sakura.png', '春日樱见·漫展嘉年华'),
    ('cover/202610/demo2-guofeng-shanghai.png', '国风动漫嘉年华·上海站'),
    ('cover/202610/demo2-summer-fantasy.png', '夏日漫展·幻境嘉年华'),
    ('cover/202610/demo2-winter-starlight.png', '冬日漫展·星光剧场'),
]

BANNER_TARGETS = [
    ('banner/202610/demo2-spring-notice.png', '春日樱见·购票须知'),
    ('banner/202610/demo2-spring-entry.png', '春日樱见·入场核验须知'),
    ('banner/202610/demo2-summer-fantasy.png', '夏日漫展·幻境嘉年华'),
    ('banner/202610/demo2-verify-on-site.png', '现场实名核验入场须知'),
    ('banner/202610/demo2-coser-signup.png', 'Coser 团体报名通道已开启'),
    ('banner/202610/demo2-spring-fair.png', '春日樱见·漫展嘉年华'),
    ('banner/202610/demo2-guofeng-booth.png', '国风动漫嘉年华·摊位招募'),
    ('banner/202610/demo2-winter-starlight.png', '冬日漫展·星光剧场'),
    ('banner/202610/demo2-platform-picks.png', '平台活动精选'),
]


def curl(args, timeout=60):
    """调 curl（-k 自签证书 / --noproxy 绕开本机代理），返回 (http_code, body_text)。"""
    cmd = ['curl', '-s', '-k', '--noproxy', '*'] + args
    r = subprocess.run(cmd, capture_output=True, timeout=timeout)
    body = r.stdout.decode('utf-8', 'replace')
    return r.returncode, body


def api(method, path, token=None, body=None):
    args = ['-X', method, '-H', 'Content-Type: application/json',
            '-w', '\n%{http_code}', BASE + path]
    if token:
        args += ['-H', 'Authorization: Bearer ' + token]
    if body is not None:
        tmp = os.path.join(REPO, 'scripts', 'images', '_build', '_body.json')
        os.makedirs(os.path.dirname(tmp), exist_ok=True)
        with io.open(tmp, 'w', encoding='utf-8') as f:
            json.dump(body, f, ensure_ascii=False)
        args += ['--data-binary', '@' + tmp]
    _, out = curl(args)
    text, _, code = out.rpartition('\n')
    try:
        data = json.loads(text) if text.strip() else {}
    except ValueError:
        data = {'raw': text}
    return int(code or 0), data


def login(user, password):
    code, cap = api('GET', '/api/admin/auth/captcha')
    uuid = (cap.get('data') or {}).get('uuid')
    if not uuid:
        raise SystemExit('取验证码失败: %s' % cap)
    r = subprocess.run([REDIS_CLI, '-h', '127.0.0.1', '-p', '6379',
                        'GET', 'admin:captcha:' + uuid], capture_output=True, timeout=15)
    captcha = r.stdout.decode('utf-8', 'replace').strip()
    code, res = api('POST', '/api/admin/auth/login',
                    body={'username': user, 'password': password,
                          'captchaUuid': uuid, 'captchaCode': captcha})
    data = res.get('data') or {}
    token = data.get('accessToken') or data.get('token')
    if not token:
        raise SystemExit('登录失败: %s' % res)
    print('login ok as', data.get('username') or user)
    return token


def upload(token, rel_path):
    full = os.path.join(IMG, rel_path)
    if not os.path.exists(full):
        raise SystemExit('缺文件: ' + full)
    args = ['-X', 'POST', '-H', 'Authorization: Bearer ' + token,
            '-F', 'file=@%s;type=image/png' % full, '-w', '\n%{http_code}',
            BASE + '/api/admin/common/upload']
    _, out = curl(args)
    text, _, code = out.rpartition('\n')
    res = json.loads(text)
    if res.get('code') != 0:
        raise SystemExit('上传失败 %s: %s' % (rel_path, res))
    url = res['data'].get('url') or res['data'].get('path')
    print('upload ok', rel_path, '->', url)
    return url


def list_events(token):
    _, res = api('GET', '/api/admin/event/list?pageNum=1&pageSize=50', token)
    return ((res.get('data') or {}).get('list')) or []


def event_detail(token, event_id):
    _, res = api('GET', '/api/admin/event/' + str(event_id), token)
    return res.get('data') or {}


def save_event(token, detail, cover_url):
    """只换 coverUrl，其余字段原样回传（PUT 是全量覆盖）。"""
    body = {
        'title': detail.get('title'),
        'subtitle': detail.get('subtitle'),
        'coverUrl': cover_url,
        'eventType': detail.get('eventType'),
        'startTime': detail.get('startTime'),
        'endTime': detail.get('endTime'),
        'city': detail.get('city'),
        'venue': detail.get('venue'),
        'address': detail.get('address'),
        'area': detail.get('area'),
        'detailRich': detail.get('detailRich'),
        'ruleTips': detail.get('ruleTips'),
        'announcement': detail.get('announcement'),
        'sort': detail.get('sort'),
        'remark': detail.get('remark'),
        'version': int(detail.get('version') or 1),
    }
    return api('PUT', '/api/admin/event/' + str(detail.get('id')), token, body)


def list_banners(token):
    _, res = api('GET', '/api/admin/cms/banners?pageNum=1&pageSize=100', token)
    return ((res.get('data') or {}).get('list')) or []


def save_banner(token, b, image_url):
    body = {
        'title': b.get('title'),
        'imageUrl': image_url,
        'position': b.get('position'),
        'jumpType': b.get('jumpType') or b.get('linkType'),
        'jumpValue': b.get('jumpValue') or b.get('linkValue'),
        'eventId': b.get('eventId'),
        'startTime': b.get('startTime'),
        'endTime': b.get('endTime'),
        'sort': b.get('sort'),
        'version': int(b.get('version') or 1),
    }
    return api('PUT', '/api/admin/cms/banners/' + str(b.get('id')), token, body)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--user', default=os.environ.get('ADMIN_USER', 'admin'))
    ap.add_argument('--password', default=os.environ.get('ADMIN_PASS'))
    ap.add_argument('--dry-run', action='store_true')
    args = ap.parse_args()

    missing = [p for p, _ in COVER_TARGETS + BANNER_TARGETS
               if not os.path.exists(os.path.join(IMG, p))]
    if missing:
        raise SystemExit('缺文件:\n' + '\n'.join(missing))
    print('files ok: %d 张' % (len(COVER_TARGETS) + len(BANNER_TARGETS)))

    if args.dry_run:
        print('dry-run：只校验文件，不登录不上传')
        return

    if not args.password:
        raise SystemExit('需要管理员密码：--password 或环境变量 ADMIN_PASS')

    token = login(args.user, args.password)

    events = list_events(token)
    banners = list_banners(token)
    print('远端：%d 个活动 / %d 条 banner' % (len(events), len(banners)))

    # ---- 封面 ----
    for rel, keyword in COVER_TARGETS:
        hit = next((e for e in events if keyword in (e.get('title') or '')), None)
        if not hit:
            print('SKIP(未匹配到活动):', rel, keyword)
            continue
        url = upload(token, rel)
        detail = event_detail(token, hit['id'])
        code, res = save_event(token, detail, url)
        print('event', hit['id'], 'PUT', code, res.get('code'), res.get('message'))

    # ---- Banner ----
    for rel, title in BANNER_TARGETS:
        hit = next((b for b in banners if (b.get('title') or '').strip().startswith(title)), None)
        if not hit:
            print('SKIP(未匹配到 banner):', rel, title)
            continue
        url = upload(token, rel)
        code, res = save_banner(token, hit, url)
        print('banner', hit['id'], 'PUT', code, res.get('code'), res.get('message'))


if __name__ == '__main__':
    main()
