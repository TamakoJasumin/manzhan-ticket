# -*- coding: utf-8 -*-
"""生成演示图 PNG（微信 <image> 不支持 SVG，SVG 方案已废弃）。

产物输出到 scripts/demo-assets/{banner,cover}/ 交付目录（demo-<key>.png），
由运维手动拷入 uploads/banner|cover/202610/，经 /api/public/file/** 提供；
不再写入 classpath 静态资源（static/demo 已删除）。"""
import os
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFont

FONT_DIR = r'C:\Windows\Fonts'
REG = (os.path.join(FONT_DIR, 'msyh.ttc'), 0)      # Microsoft YaHei 常规
BOLD = (os.path.join(FONT_DIR, 'msyhbd.ttc'), 0)   # Microsoft YaHei 粗体

OUT_BANNER = r'f:\ticket\manzhan-ticket\scripts\demo-assets\banner'
OUT_COVER = r'f:\ticket\manzhan-ticket\scripts\demo-assets\cover'


def font(spec, size):
    return ImageFont.truetype(spec[0], size, index=spec[1])


def hx(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def gradient(w, h, c1, c2):
    xs = np.linspace(0, 1, w, dtype=np.float32)
    ys = np.linspace(0, 1, h, dtype=np.float32)
    gx, gy = np.meshgrid(xs, ys)
    t = np.clip((gx + gy) / 2.0, 0, 1)
    a = np.array(c1, dtype=np.float32)
    b = np.array(c2, dtype=np.float32)
    arr = a[None, None, :] * (1 - t[..., None]) + b[None, None, :] * t[..., None]
    arr = np.clip(arr, 0, 255).astype(np.uint8)
    return Image.fromarray(arr, 'RGB').convert('RGBA')


def overlay(size):
    return Image.new('RGBA', size, (0, 0, 0, 0))


def comp(base, ov):
    return Image.alpha_composite(base, ov).convert('RGB')


def circle(d, cx, cy, r, rgb, a):
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=rgb + (int(a * 255),))


def rrect(d, x, y, w, h, rgb, a, radius=0):
    d.rounded_rectangle([x, y, x + w, y + h], radius=radius, fill=rgb + (int(a * 255),))


def tri(d, pts, rgb, a):
    d.polygon(pts, fill=rgb + (int(a * 255),))


def star(d, cx, cy, R, r, rgb, a, rot=-90):
    pts = []
    for i in range(10):
        ang = math.radians(rot + i * 36)
        rad = R if i % 2 == 0 else r
        pts.append((cx + rad * math.cos(ang), cy + rad * math.sin(ang)))
    d.polygon(pts, fill=rgb + (int(a * 255),))


def text(d, x, y, s, fnt, rgb, a):
    d.text((x, y), s, font=fnt, fill=rgb + (int(a * 255),), anchor='ls')


W_B, H_B = 750, 280
W_C, H_C = 750, 420


def build_banner(c1, c2, accent, accent_lt, title, sub):
    ov = overlay((W_B, H_B))
    d = ImageDraw.Draw(ov)
    circle(d, 640, 60, 120, (255, 255, 255), 0.10)
    circle(d, 700, 230, 90, (255, 255, 255), 0.08)
    circle(d, 600, 200, 34, accent, 0.35)
    circle(d, 672, 140, 16, accent_lt, 0.55)
    text(d, 48, 140, title, font(BOLD, 46), (255, 255, 255), 1.0)
    text(d, 48, 192, sub, font(REG, 24), (255, 255, 255), 0.82)
    rrect(d, 48, 216, 96, 6, accent, 1.0, radius=3)
    return comp(gradient(W_B, H_B, c1, c2), ov)


def build_cover(c1, c2, accent, accent_lt, title, sub, flag_seq, stars=None, ticket=False):
    ov = overlay((W_C, H_C))
    d = ImageDraw.Draw(ov)
    # 顶部彩旗
    x0, step, tw, th = 16, 56, 34, 30
    for i in range(len(flag_seq)):
        col, a = flag_seq[i]
        x = x0 + i * step
        tri(d, [(x, 14), (x + tw, 14), (x + tw / 2, 14 + th)], col, a)
    # 背景圆
    circle(d, 668, 70, 120, (255, 255, 255), 0.10)
    circle(d, 720, 330, 86, (255, 255, 255), 0.08)
    circle(d, 620, 300, 30, accent, 0.40)
    circle(d, 690, 220, 14, accent_lt, 0.60)
    if stars:
        for (cx, cy, R, r, a) in stars:
            star(d, cx, cy, R, r, (255, 255, 255), a)
    if ticket:
        tk = overlay((W_C, H_C))
        td = ImageDraw.Draw(tk)
        rrect(td, 536 - 85, 140 - 60, 170, 120, (255, 255, 255), 0.16, radius=14)
        circle(td, 536 + 60, 140, 16, accent, 0.5)
        tk = tk.rotate(-10, center=(536, 140), resample=Image.BICUBIC)
        ov = Image.alpha_composite(ov, tk)
    text(d, 48, 216, title, font(BOLD, 52), (255, 255, 255), 1.0)
    text(d, 48, 272, sub, font(REG, 26), (255, 255, 255), 0.85)
    rrect(d, 48, 304, 104, 7, accent, 1.0, radius=3.5)
    return comp(gradient(W_C, H_C, c1, c2), ov)


def flag_seq(col_a, a_a, col_b, a_b):
    seq = []
    for i in range(13):
        if i % 4 == 1:
            seq.append((col_b, a_b))
        elif i % 4 == 3:
            seq.append((col_b, a_b))
        else:
            seq.append(((255, 255, 255), 0.30))
    return seq


# ---- 配置：与源 SVG 完全一致 ----
WHITE = (255, 255, 255)
banners = [
    ('summer', hx('#ff8a4c'), hx('#ff5a5f'), hx('#ffd166'), hx('#ffe8b0'),
     '夏日漫展·幻境嘉年华', '两天展期 · 一票通行 · 含限定周边'),
    ('winter', hx('#4a5bd0'), hx('#7b3fa0'), hx('#7fd4ff'), hx('#cfe9ff'),
     '冬日漫展·星光剧场', '室内场馆 · 小而精的主题快闪'),
    ('verify-notice', hx('#2fa88a'), hx('#1f7a6b'), hx('#a8e6cf'), hx('#d9f5ec'),
     '现场实名核验入场须知', '一票一证 · 请携带证件原件'),
    ('coser-signup', hx('#a63fc0'), hx('#6d2fb8'), hx('#ffb3e6'), hx('#f5d9ff'),
     'Coser 团体报名通道已开启', '组队报名 · 名额有限'),
]

covers = [
    ('summer', hx('#ff8a4c'), hx('#ff5a5f'), hx('#ffd166'), hx('#ffe8b0'),
     '夏日漫展·幻境嘉年华', '两天展期 · 一票通行 · 含限定周边',
     flag_seq(hx('#ffe8b0'), 0.45, hx('#ffd166'), 0.45), None, True),
    ('winter', hx('#4a5bd0'), hx('#7b3fa0'), hx('#7fd4ff'), hx('#cfe9ff'),
     '冬日漫展·星光剧场', '室内场馆 · 小而精的主题快闪',
     flag_seq(hx('#cfe9ff'), 0.45, hx('#7fd4ff'), 0.45),
     [(120, 73.5, 13.5, 6.5, 0.50), (250, 109.5, 13.5, 6.5, 0.35),
      (600, 87.5, 13.5, 6.5, 0.55), (472, 65.5, 13.5, 6.5, 0.30),
      (668, 181.5, 13.5, 6.5, 0.40)], False),
]

os.makedirs(OUT_BANNER, exist_ok=True)
os.makedirs(OUT_COVER, exist_ok=True)

for name, c1, c2, ac, acl, t, s in banners:
    img = build_banner(c1, c2, ac, acl, t, s)
    p = os.path.join(OUT_BANNER, 'demo-' + name + '.png')
    img.save(p)
    print('wrote', p)

for name, c1, c2, ac, acl, t, s, seq, stars, ticket in covers:
    img = build_cover(c1, c2, ac, acl, t, s, seq, stars, ticket)
    p = os.path.join(OUT_COVER, 'demo-' + name + '.png')
    img.save(p)
    print('wrote', p)

print('DONE')
