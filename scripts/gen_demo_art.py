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
.cv{position:relative;width:%(w)dpx;height:%(h)dpx;background:%(ink)s;overflow:hidden}
.grid{position:absolute;inset:0;
  background-image:linear-gradient(rgba(250,247,242,.06) 1px,transparent 1px),
                   linear-gradient(90deg,rgba(250,247,242,.06) 1px,transparent 1px);
  background-size:52px 52px}
.accent{position:absolute;right:0;top:0;bottom:182px;width:12px;background:%(acid)s}
.body{position:absolute;left:44px;right:64px;top:56px}
.kick{font-size:17px;font-weight:800;letter-spacing:.22em;color:rgba(250,247,242,.62)}
.tt{margin-top:26px;font-size:54px;line-height:1.12;font-weight:800;letter-spacing:-.045em;
  color:%(paper)s}
.meta{margin-top:20px;font-size:19px;font-weight:700;color:rgba(250,247,242,.62);letter-spacing:.02em}
/* 水印字：填充中部留白，只当纹理；不承载信息，缩略图下也读不出字 */
.ghost{position:absolute;left:44px;bottom:200px;font-size:152px;font-weight:900;
  letter-spacing:-.07em;line-height:.9;color:rgba(250,247,242,.05);white-space:nowrap}

/* 票根底：虚线 + 左右半圆缺口，缺口底色＝图底色（不是透明） */
.perf{position:absolute;left:0;right:0;top:818px;border-top:2px dashed rgba(250,247,242,.34);
  margin:0 44px}
.perf::before,.perf::after{content:'';position:absolute;top:-18px;width:36px;height:36px;
  border-radius:50%%;background:%(ink)s;border:2px solid rgba(250,247,242,.34)}
.perf::before{left:-62px}
.perf::after{right:-62px}

.stub{position:absolute;left:44px;right:64px;bottom:44px;
  display:flex;align-items:flex-end;justify-content:space-between}
.stub_k{font-size:15px;font-weight:800;letter-spacing:.18em;color:rgba(250,247,242,.45)}
.stub_v{margin-top:10px;font-size:26px;font-weight:800;letter-spacing:-.02em;color:%(paper)s}
.stub_b{display:flex;align-items:center;gap:10px}
.dot{width:12px;height:12px;border-radius:50%%;background:%(acid)s}
.badge{font-size:16px;font-weight:800;letter-spacing:.06em;color:rgba(250,247,242,.72)}
</style></head><body><div class="cv">
  <div class="grid"></div><div class="accent"></div>
  <div class="body">
    <div class="kick">%(kick)s</div>
    <div class="tt">%(title)s</div>
    <div class="meta">%(meta)s</div>
  </div>
  <div class="ghost">%(ghost)s</div>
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
.bg{position:absolute;inset:0;
  background-image:linear-gradient(rgba(250,247,242,.06) 1px,transparent 1px),
                   linear-gradient(90deg,rgba(250,247,242,.06) 1px,transparent 1px);
  background-size:52px 52px}
.scrim{position:absolute;inset:0;background:rgba(20,17,15,.34)}
/* 右侧 acid 竖条：与详情页图头同一个记号，让 banner 和封面成一套 */
.accent{position:absolute;right:0;top:0;bottom:0;width:12px;background:%(acid)s}
.txt{position:absolute;left:44px;right:76px;bottom:44px}
.kick{font-size:17px;font-weight:800;letter-spacing:.22em;color:rgba(250,247,242,.62)}
.tt{margin-top:12px;font-size:38px;line-height:1.08;font-weight:800;letter-spacing:-.05em;
  color:%(paper)s}
.tt em{font-style:normal;color:%(acid)s}
</style></head><body><div class="bn">
  <div class="bg"></div><div class="scrim"></div><div class="accent"></div>
  <div class="txt"><div class="kick">%(kick)s</div><div class="tt">%(title)s</div></div>
</div></body></html>"""

TYPE_KICK = {
    'TICKET': 'TICKET · 售票',
    'SIGNUP': 'SIGNUP · 报名',
    'MIXED': 'MIXED · 售票 + 报名',
}

# 4 个演示活动的封面（数据来自 GET /api/events，标题去掉「（演示活动）」后缀）
COVERS = [
    dict(slug='spring-sakura', ghost='SAKURA', kick=TYPE_KICK['MIXED'], title='春日樱见<br>漫展嘉年华',
         meta='上海 · 04.18 — 04.20', stub='MIXED · 售票 + 报名', badge='5 个票种'),
    dict(slug='guofeng-shanghai', ghost='GUOFENG', kick=TYPE_KICK['SIGNUP'], title='国风动漫<br>嘉年华',
         meta='上海站 · 05.01 — 05.03', stub='SIGNUP · 报名专场', badge='4 个报名项'),
    dict(slug='summer-fantasy', ghost='SUMMER', kick=TYPE_KICK['TICKET'], title='夏日漫展<br>幻境嘉年华',
         meta='上海 · 07.12 — 07.14', stub='TICKET · 售票专场', badge='4 个票种'),
    dict(slug='winter-starlight', ghost='WINTER', kick=TYPE_KICK['TICKET'], title='冬日漫展<br>星光剧场',
         meta='杭州 · 12.20 — 12.22', stub='TICKET · 售票专场', badge='3 个票种'),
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
            kick=c['kick'], title=c['title'], meta=c['meta'],
            stub=c['stub'], badge=c['badge'], ghost=c['ghost'],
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
