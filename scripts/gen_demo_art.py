# -*- coding: utf-8 -*-
"""按 2026-10 新 UI（UI-SCREENS.html）重出演示封面与 Banner，交后端上传。

## 为什么用 Chrome 而不是 PIL
演示图里有大量中文与「墨线 / 网格 / 字距」这类只有 CSS 能精确表达的细节；
PIL 画中文要手工排版，且字重字距都对不上稿子。这里直接**搬稿子的 CSS**，
用 chrome-headless-shell 截 750 宽的画布，产物与稿子同源。

## 尺寸口径
稿面是 375pt 宽，实现 750px（@2x）：
- 封面 3:4 → 750×1000
- Banner → 750×280（稿子 132pt 高 ≈ 264rpx，取 280 与既有 banner 一致）

## 纪律（与小程序端一致）
- 只用系统字，不引入网络字体；层级靠字重 + 字距
- 网格线 rgba(250,247,242,.06)，1px；不画模糊阴影、不画贴图
- acid(#D9F73C) 全站唯一强调色，只给「右侧竖条 / 标题里的一个词」
- **不把轮播指示器画进图里**：小程序首页是自绘长短条，画进图里会变成两套

## 产物
scripts/images/cover/202610/demo2-<slug>.png
scripts/images/banner/202610/demo2-<slug>.png
"""
import io
import os
import subprocess

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MONTH = '202610'
OUT_COVER = os.path.join(REPO, 'scripts', 'images', 'cover', MONTH)
OUT_BANNER = os.path.join(REPO, 'scripts', 'images', 'banner', MONTH)
BUILD = os.path.join(REPO, 'scripts', 'images', '_build')
CHROME = 'C:/Users/Admin/AppData/Local/ms-playwright/chromium_headless_shell-1208/chrome-headless-shell-win64/chrome-headless-shell.exe'

COVER_W, COVER_H = 750, 1000
BANNER_W, BANNER_H = 750, 280

# 令牌与 app.wxss 一一对应（改色时两处一起改）
INK = '#14110F'
PAPER = '#FAF7F2'
ACID = '#D9F73C'

FONT = ("-apple-system,BlinkMacSystemFont,'PingFang SC','Hiragino Sans GB',"
        "'Microsoft YaHei',sans-serif")

BASE_CSS = """
*{margin:0;padding:0;box-sizing:border-box}
html,body{width:%(w)dpx;height:%(h)dpx;overflow:hidden}
body{font-family:%(font)s;-webkit-font-smoothing:antialiased}
"""

# ---------------- 封面 750x1000 ----------------
COVER_HTML = """<!doctype html><html><head><meta charset="utf-8"><style>
%(base)s
.cv{position:relative;width:%(w)dpx;height:%(h)dpx;overflow:hidden;
  background:linear-gradient(158deg,#1B1815 0%%,#14110F 54%%,#0E0C0A 100%%)}
/* 右侧 acid 竖条：全高，是这张海报唯一的强调色 */
.accent{position:absolute;right:0;top:0;bottom:0;width:12px;background:%(acid)s}
.body{position:absolute;left:44px;right:64px;top:56px}
.kick{font-size:17px;font-weight:800;letter-spacing:.22em;color:rgba(250,247,242,.62)}
.tt{margin-top:28px;font-size:66px;line-height:1.1;font-weight:800;letter-spacing:-.05em;
  color:%(paper)s}
/* 日期是这一块的视觉锚：等宽 + 收紧字距，比再加一行小字更有重量 */
.date{margin-top:52px;font-family:ui-monospace,'SF Mono',Consolas,monospace;
  font-size:92px;font-weight:800;letter-spacing:-.05em;line-height:1;
  color:rgba(250,247,242,.94);white-space:nowrap}
.city{margin-top:24px;font-size:22px;font-weight:700;letter-spacing:.02em;
  color:rgba(250,247,242,.6)}

/* 撕口：只留虚线，不画两侧缺口（750 宽下缺口会被裁成半圈，看着像断线） */
.perf{position:absolute;left:44px;right:56px;top:812px;
  border-top:2px dashed rgba(250,247,242,.26)}

.stub{position:absolute;left:44px;right:64px;bottom:44px;
  display:flex;align-items:flex-end;justify-content:space-between}
.stub_k{font-size:15px;font-weight:800;letter-spacing:.18em;color:rgba(250,247,242,.45)}
.stub_v{margin-top:10px;font-size:26px;font-weight:800;letter-spacing:-.02em;color:%(paper)s}
.stub_b{display:flex;align-items:center;gap:10px}
.dot{width:12px;height:12px;border-radius:50%%;background:%(acid)s}
.badge{font-size:16px;font-weight:800;letter-spacing:.06em;color:rgba(250,247,242,.72)}
</style></head><body><div class="cv">
  <div class="accent"></div>
  <div class="body">
    <div class="kick">%(kick)s</div>
    <div class="tt">%(title)s</div>
    <div class="date">%(date)s</div>
    <div class="city">%(city)s</div>
  </div>
  <div class="perf"></div>
  <div class="stub">
    <div>
      <div class="stub_k">漫 展 票 务</div>
      <div class="stub_v">%(stub)s</div>
    </div>
    <div class="stub_b"><div class="dot"></div><div class="badge">%(badge)s</div></div>
  </div>
</div></body></html>"""

# ---------------- Banner 750x280 ----------------
BANNER_HTML = """<!doctype html><html><head><meta charset="utf-8"><style>
%(base)s
.bn{position:relative;width:%(w)dpx;height:%(h)dpx;overflow:hidden;
  background:linear-gradient(150deg,#1B1815 0%%,#2A2118 60%%,#3A2A1C 100%%)}
.scrim{position:absolute;inset:0;background:rgba(20,17,15,.34)}
/* 右侧 acid 竖条：与详情页图头同一个记号，让 banner 和封面成一套 */
.accent{position:absolute;right:0;top:0;bottom:0;width:12px;background:%(acid)s}
.txt{position:absolute;left:44px;right:76px;bottom:44px}
.kick{font-size:17px;font-weight:800;letter-spacing:.22em;color:rgba(250,247,242,.62)}
.tt{margin-top:12px;font-size:38px;line-height:1.08;font-weight:800;letter-spacing:-.05em;
  color:%(paper)s}
.tt em{font-style:normal;color:%(acid)s}
</style></head><body><div class="bn">
  <div class="scrim"></div><div class="accent"></div>
  <div class="txt"><div class="kick">%(kick)s</div><div class="tt">%(title)s</div></div>
</div></body></html>"""

TYPE_KICK = {
    'TICKET': 'TICKET · 售票',
    'SIGNUP': 'SIGNUP · 报名',
    'MIXED': 'MIXED · 售票 + 报名',
}

# 4 个演示活动的封面（数据来自 GET /api/events，标题去掉「（演示活动）」后缀）
COVERS = [
    dict(slug='spring-sakura', kick=TYPE_KICK['MIXED'], title='春日樱见<br>漫展嘉年华',
         date='04.18 — 04.20', city='上海', stub='MIXED · 售票 + 报名', badge='5 个票种'),
    dict(slug='guofeng-shanghai', kick=TYPE_KICK['SIGNUP'], title='国风动漫<br>嘉年华',
         date='05.01 — 05.03', city='上海站', stub='SIGNUP · 报名专场', badge='4 个报名项'),
    dict(slug='summer-fantasy', kick=TYPE_KICK['TICKET'], title='夏日漫展<br>幻境嘉年华',
         date='07.12 — 07.14', city='上海', stub='TICKET · 售票专场', badge='4 个票种'),
    dict(slug='winter-starlight', kick=TYPE_KICK['TICKET'], title='冬日漫展<br>星光剧场',
         date='12.20 — 12.22', city='杭州', stub='TICKET · 售票专场', badge='3 个票种'),
]

# 9 条 Banner（标题里用 <em> 标一个 acid 词，全图只强调一处）
BANNERS = [
    dict(slug='spring-notice', kick='NOTICE · 购票须知', title='春日樱见 · <em>购票须知</em>'),
    dict(slug='spring-entry', kick='NOTICE · 入场核验', title='春日樱见 · <em>入场核验</em>须知'),
    dict(slug='summer-fantasy', kick='TICKET · 售票中', title='夏日漫展 · <em>幻境嘉年华</em>'),
    dict(slug='verify-on-site', kick='NOTICE · 实名入场', title='现场<em>实名核验</em>入场须知'),
    dict(slug='coser-signup', kick='SIGNUP · 报名通道', title='Coser 团体<em>报名</em>通道已开启'),
    dict(slug='spring-fair', kick='MIXED · 售票 + 报名', title='春日樱见 · <em>漫展嘉年华</em>'),
    dict(slug='guofeng-booth', kick='SIGNUP · 摊位招募', title='国风动漫嘉年华 · <em>摊位招募</em>'),
    dict(slug='winter-starlight', kick='TICKET · 售票中', title='冬日漫展 · <em>星光剧场</em>'),
    dict(slug='platform-picks', kick='PICKS · 平台精选', title='平台<em>活动精选</em>'),
]


def render(html, out_png, w, h):
    os.makedirs(BUILD, exist_ok=True)
    os.makedirs(os.path.dirname(out_png), exist_ok=True)
    name = os.path.basename(out_png).replace('.png', '')
    html_path = os.path.join(BUILD, name + '.html')
    with io.open(html_path, 'w', encoding='utf-8') as f:
        f.write(html)
    cmd = [
        CHROME, '--headless=new', '--no-sandbox', '--disable-gpu',
        '--hide-scrollbars', '--force-device-scale-factor=1',
        '--window-size=%d,%d' % (w, h),
        '--screenshot=' + out_png,
        'file:///' + html_path.replace('\\', '/'),
    ]
    r = subprocess.run(cmd, capture_output=True, timeout=60)
    return r.returncode == 0 and os.path.exists(out_png)


def main():
    ok = fail = 0

    for c in COVERS:
        html = COVER_HTML % dict(
            base=BASE_CSS % dict(w=COVER_W, h=COVER_H, font=FONT),
            w=COVER_W, h=COVER_H, ink=INK, paper=PAPER, acid=ACID,
            kick=c['kick'], title=c['title'], date=c['date'], city=c['city'],
            stub=c['stub'], badge=c['badge'],
        )
        out = os.path.join(OUT_COVER, 'demo2-%s.png' % c['slug'])
        if render(html, out, COVER_W, COVER_H):
            ok += 1
            print('cover ok', out)
        else:
            fail += 1
            print('cover FAIL', c['slug'])

    for b in BANNERS:
        html = BANNER_HTML % dict(
            base=BASE_CSS % dict(w=BANNER_W, h=BANNER_H, font=FONT),
            w=BANNER_W, h=BANNER_H, ink=INK, paper=PAPER, acid=ACID,
            kick=b['kick'], title=b['title'],
        )
        out = os.path.join(OUT_BANNER, 'demo2-%s.png' % b['slug'])
        if render(html, out, BANNER_W, BANNER_H):
            ok += 1
            print('banner ok', out)
        else:
            fail += 1
            print('banner FAIL', b['slug'])

    print('done ok=%d fail=%d' % (ok, fail))


if __name__ == '__main__':
    main()
