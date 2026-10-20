#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""生成详情页横图演示素材（16:9，1280×720）。

为什么单独出图：详情页图头改成 16:9 横滑后，仓里只有 3:4 竖版封面，
裁成横条会把海报标题切掉 —— 演示时必须用真横图，否则看起来像 bug。

样式与「票根体系」同源：墨底 + 48px 网格 + 等宽日期 + 右侧酸黄竖条，
字只用系统字（与小程序一致，不引外部字体）。

用法：
    python scripts/gen_detail_art.py
产物：scripts/images/detail/202610/demo-detail-*.png
"""

import io
import os
import subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, 'scripts', 'images', 'detail', '202610')
TMP_HTML = os.path.join(OUT_DIR, '_card.html')
CHROME = r'C:\Users\Admin\AppData\Local\ms-playwright\chromium-1208\chrome-win64\chrome.exe'

CARDS = [
    {
        'file': 'demo-detail-1.png',
        'kick': 'COMIC CON · CHENGDU',
        'title': '春日漫游<br>同人展 2026',
        'date': '04.18 — 04.20 · 世纪城 2 号馆',
        'bg': '#14110F',
        'accent': '#D9F73C',
    },
    {
        'file': 'demo-detail-2.png',
        'kick': 'COSPLAY ONLY',
        'title': '霓虹回声<br>Cos 专场',
        'date': '05.02 — 05.03 · 东郊记忆',
        'bg': '#2A2F86',
        'accent': '#D9F73C',
    },
]

TPL = u'''<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
  *{{margin:0;padding:0;box-sizing:border-box}}
  html,body{{width:1280px;height:720px;overflow:hidden;background:{bg};
    font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Hiragino Sans GB','Microsoft YaHei',sans-serif;
    -webkit-font-smoothing:antialiased}}
  .card{{position:relative;width:1280px;height:720px;background:{bg};overflow:hidden;
    display:flex;flex-direction:column;justify-content:flex-end;padding:0 72px 96px}}
  .grid{{position:absolute;left:0;right:0;top:0;bottom:0;
    background-image:linear-gradient(rgba(250,247,242,.07) 1px,transparent 1px),
                     linear-gradient(90deg,rgba(250,247,242,.07) 1px,transparent 1px);
    background-size:48px 48px}}
  .accent{{position:absolute;right:0;top:0;bottom:0;width:24px;background:{accent}}}
  .kick{{position:relative;font-size:20px;font-weight:800;letter-spacing:.24em;color:rgba(250,247,242,.62)}}
  .title{{position:relative;margin-top:20px;font-size:92px;line-height:.98;font-weight:800;
    letter-spacing:-.055em;color:#FAF7F2}}
  .date{{position:relative;margin-top:26px;font-size:24px;font-weight:600;letter-spacing:.04em;
    color:rgba(250,247,242,.72);
    font-family:ui-monospace,'SF Mono',Menlo,Consolas,monospace;font-variant-numeric:tabular-nums}}
</style></head><body>
<div class="card">
  <div class="grid"></div>
  <div class="accent"></div>
  <div class="kick">{kick}</div>
  <div class="title">{title}</div>
  <div class="date">{date}</div>
</div>
</body></html>
'''


def main():
    if not os.path.isdir(OUT_DIR):
        os.makedirs(OUT_DIR)
    for card in CARDS:
        html = TPL.format(**card)
        with io.open(TMP_HTML, 'w', encoding='utf-8', newline='\n') as fh:
            fh.write(html)
        out = os.path.join(OUT_DIR, card['file'])
        if os.path.exists(out):
            os.remove(out)
        cmd = [
            CHROME, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-proxy-server',
            '--force-device-scale-factor=1', '--window-size=1280,720',
            '--screenshot=' + out, 'file:///' + TMP_HTML.replace('\\', '/'),
        ]
        subprocess.check_call(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        print('OK', out, os.path.getsize(out), 'bytes')
    os.remove(TMP_HTML)


if __name__ == '__main__':
    main()
