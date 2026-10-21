# -*- coding: utf-8 -*-
"""生成演示头像（票根体系，2026-10-21）。

## 为什么需要
`user.avatar_url` / `admin_user.avatar_url` 里躺着 `/demo/avatar/u01.svg`
一类地址 —— `static/demo/` 已随「演示图走真实上传通道」的裁决清空，
这些地址必然 404。仓库内原本没有头像素材，故按项目视觉语言现生成。

## 设计口径（与 scripts/gen_ui_images.py 同源）
- 底色深墨 #14110F + 细网格（对应稿里的 24px grid，256px 下取 16px）
- 中央一个纸色 #FAF7F2 首字（唯一识别符，不做渐变、不做贴图）
- 左侧主题色细条 6px（与封面「顶部 10px 细条」同一套记号，方向改为竖向）
- 右下角主题色小圆点，仅作节奏，灰度足够低
- 强调色只从票根色板取，按索引轮转，不随文案调色

## 尺寸
750 × 750 PNG —— **与封面同一个画布宽度**。这是刻意的：
网格线固定 1px，若画布缩到 256，1px 就占到宽度的 1/256（封面是 1/750），
相对线宽直接粗 3 倍，头像会变成「方格纸」而不是封面那种细纹理。
故头像沿用 750 画布 + 24px 网格 + 1px 线 + α0.055，参数与 gen_ui_images.py 完全一致；
客户端按 96~160rpx 显示时自然缩到细纹理，与封面在列表里的观感同源。

## 用法
    python scripts/gen_avatar_images.py            # 读 manifest.json 生成
产物：scripts/images/avatar/202610/avatar-<key>.png，随后走 COM-01 上传绑定。
manifest.json 形如 [{"key": "u01", "label": "晚"}, {"key": "admin-01", "label": "O"}]。
"""
import json
import os
import sys

from PIL import ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from gen_demo_png import BOLD, font, overlay, rrect, circle, comp

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(REPO, 'scripts', 'images', 'avatar', '202610')
MANIFEST = os.path.join(REPO, 'scripts', 'images', 'avatar', 'manifest.json')

INK = (20, 17, 15)          # #14110F
PAPER = (250, 247, 242)     # #FAF7F2
ACID = (217, 247, 60)       # #D9F73C 全站唯一强调色
CORAL = (255, 77, 87)
GREEN = (74, 222, 128)
ORANGE = (255, 138, 76)
ICE = (127, 212, 255)
PINK = (255, 179, 230)
GOLD = (255, 209, 102)

PALETTE = [ACID, ICE, PINK, GOLD, GREEN, CORAL, ORANGE]
SIZE = 750          # 与封面同宽：让 1px 网格的相对线宽与封面一致
GRID_STEP = 24      # 封面同值
GRID_ALPHA = 0.055  # 封面同值


def draw_grid(d, w, h, step=GRID_STEP, alpha=GRID_ALPHA):
    for x in range(0, w, step):
        rrect(d, x, 0, 1, h, PAPER, alpha)
    for y in range(0, h, step):
        rrect(d, 0, y, w, 1, PAPER, alpha)


def build(label, accent):
    base = overlay((SIZE, SIZE))
    d = ImageDraw.Draw(base)
    d.rectangle([0, 0, SIZE, SIZE], fill=INK + (255,))
    draw_grid(d, SIZE, SIZE)

    # 左侧主题色细条（竖向记号，与封面顶部 10px 细条同一套语言）
    rrect(d, 0, 0, 10, SIZE, accent, 1.0)
    # 右下角小圆点
    circle(d, SIZE - 110, SIZE - 110, 22, accent, 0.55)

    # 中央首字：按字宽自适应
    ch = label[:1] or '漫'
    size = 340 if len(ch) == 1 else 240
    f = font(BOLD, size)
    box = d.textbbox((0, 0), ch, font=f)
    tw, th = box[2] - box[0], box[3] - box[1]
    d.text(((SIZE - tw) / 2 - box[0], (SIZE - th) / 2 - box[1]), ch, font=f, fill=PAPER + (255,))

    return comp(base, overlay((SIZE, SIZE)))


def main():
    with open(MANIFEST, encoding='utf-8') as f:
        items = json.load(f)
    os.makedirs(OUT, exist_ok=True)
    for i, it in enumerate(items):
        img = build(it['label'], PALETTE[i % len(PALETTE)])
        p = os.path.join(OUT, 'avatar-%s.png' % it['key'])
        img.save(p)
        print('avatar %-12s %-4s %s' % (it['key'], it['label'], img.size))
    print('DONE -> %s (%d 张)' % (OUT, len(items)))


if __name__ == '__main__':
    main()
