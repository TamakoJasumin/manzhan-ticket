# -*- coding: utf-8 -*-
"""
重画 23 个线性图标，并用 Chrome 渲染成 96×96 PNG（@3x），base64 后生成 icons.generated.js。

## 为什么要从 SVG data URI 换成 PNG data URI
小程序 `<image>` 加载 `data:image/svg+xml;base64,...` 时：
- iOS WKWebView：矢量渲染，清晰；
- Android X5：按**固定低分辨率光栅化**再缩放，线条发虚、边缘锯齿 ——
  用户反馈的「图标非常粗糙」主要来自这里，而不是 path 画得不好。

PNG 是位图，两端表现一致；96×96 对应 32pt 显示尺寸的 3 倍超采样，
缩到 40rpx（20pt）时线条依然锐利。

## 设计规范（与票根 UI 匹配）
- 24×24 viewBox，内容边距 2px（光学对齐：视觉重心居中）
- stroke-width 2.0（24 网格标准线宽，对应 1.5px@16pt 显示）
- round cap / round join，圆角半径 1.5~2px
- 「点」用 fill 小圆而不是零长度 path（零长度 path 依赖 linecap，渲染不稳定）
- 票据语言：ticket 用虚线齿孔，coupon 用虚线分隔

## 产物
scripts/icons-build/*.png         96×96 透明 PNG（4 tone × 23 icon = 92 张）
manzhan-miniapp/constants/icons.generated.js   92 个 base64 data URI
"""
import base64
import io
import os
import subprocess

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MINIAPP = os.path.join(os.path.dirname(REPO), 'manzhan-miniapp')
BUILD = os.path.join(REPO, 'scripts', 'icons-build')
CHROME = 'C:/Users/Admin/AppData/Local/ms-playwright/chromium_headless_shell-1208/chrome-headless-shell-win64/chrome-headless-shell.exe'

SIZE = 96  # @3x for 32pt

TONES = {
    'ink': '#14110F',
    'ink-3': '#8A8078',
    'primary': '#FF4D57',
    'inverse': '#FAF7F2',
}

# 23 个图标：只放 <svg> 内部节点，stroke 属性由模板统一加
BODIES = {
    # 票券：圆角票形 + 虚线齿孔 + 左右半圆缺口（用两条弧线表示）
    'ticket': (
        '<path d="M3 8.2a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v2.3a2.2 2.2 0 0 0 0 4.4v2.3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-2.3a2.2 2.2 0 0 0 0-4.4V8.2z"/>'
        '<path d="M12 6.4v11.2" stroke-dasharray="2.6 2.6"/>'
    ),
    # 订单：折角文档 + 三条线
    'order': (
        '<path d="M6 3.5h7.5L18 8v12.5a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4.5a1 1 0 0 1 1-1z"/>'
        '<path d="M13.5 3.5V8H18"/>'
        '<path d="M8.5 12h7M8.5 15.5h4.5"/>'
    ),
    # 购物车
    'cart': (
        '<path d="M2.5 3.5h2.4l2.4 11.3a1.5 1.5 0 0 0 1.5 1.2h9.2a1.5 1.5 0 0 0 1.5-1.2L21 6.5H5.6"/>'
        '<circle cx="9.5" cy="20" r="1.5"/>'
        '<circle cx="17.5" cy="20" r="1.5"/>'
    ),
    # 实名：证件卡 + 人像 + 芯片
    'realname': (
        '<rect x="2.5" y="5" width="19" height="14" rx="2.5"/>'
        '<circle cx="8.5" cy="10.8" r="2"/>'
        '<path d="M5.2 16.4c.6-1.6 1.8-2.4 3.3-2.4s2.7.8 3.3 2.4"/>'
        '<path d="M14.5 10h4.5M14.5 13.8h4.5"/>'
    ),
    # 通行证：卡片 + 星
    'pass': (
        '<rect x="2.5" y="5" width="19" height="14" rx="2.5"/>'
        '<path d="M12 9.6l1.15 2.3 2.55.4-1.85 1.8.45 2.5-2.3-1.2-2.3 1.2.45-2.5-1.85-1.8 2.55-.4L12 9.6z"/>'
    ),
    # 志愿者：心 + 托底线
    'volunteer': (
        '<path d="M12 19.6s-6.6-4.3-6.6-9.1A3.5 3.5 0 0 1 12 8.2a3.5 3.5 0 0 1 6.6 2.3c0 4.8-6.6 9.1-6.6 9.1z"/>'
        '<path d="M4 21.2h16"/>'
    ),
    # 优惠券：票形 + 折扣线 + 两个实心点
    'coupon': (
        '<path d="M3 7.2a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v2.3a2.2 2.2 0 0 0 0 4.4v2.3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-2.3a2.2 2.2 0 0 0 0-4.4V7.2z"/>'
        '<path d="M9.6 9.4l4.8 5.2M14.4 9.4l-4.8 5.2"/>'
        '<circle cx="9.6" cy="9.4" r="1" fill="%C%" stroke="none"/>'
        '<circle cx="14.4" cy="14.6" r="1" fill="%C%" stroke="none"/>'
    ),
    # 兑换码：礼盒 + 对称双环丝带（左右各一弯，汇于盒顶中点）
    'redeem': (
        '<rect x="3.5" y="9" width="17" height="11.5" rx="2.5"/>'
        '<path d="M3.5 13.8h17"/>'
        '<path d="M9.2 9v11.5M14.8 9v11.5"/>'
        '<path d="M12 9C10.4 9 9.2 8 9.2 6.5c0-1.3 1.2-2.4 2.8-2.4s2.8 1.1 2.8 2.4"/>'
        '<path d="M12 9c1.6 0 2.8-1 2.8-2.5 0-1.3-1.2-2.4-2.8-2.4s-2.8 1.1-2.8 2.4"/>'
    ),
    # 领取转让：向下收入
    'transfer': (
        '<path d="M12 3.8v11.4"/>'
        '<path d="M7.5 10.6L12 15l4.5-4.4"/>'
        '<path d="M4.5 19.8h15"/>'
    ),
    # 报名：表单 + 线
    'signup': (
        '<rect x="4" y="3.5" width="16" height="17" rx="2.5"/>'
        '<path d="M8.2 8.6h7.6M8.2 12.4h7.6M8.2 16.2h4.4"/>'
    ),
    # 全部：四宫格
    'all': (
        '<rect x="3.5" y="3.5" width="7" height="7" rx="1.8"/>'
        '<rect x="13.5" y="3.5" width="7" height="7" rx="1.8"/>'
        '<rect x="3.5" y="13.5" width="7" height="7" rx="1.8"/>'
        '<rect x="13.5" y="13.5" width="7" height="7" rx="1.8"/>'
    ),
    # 已完成：圆 + 勾
    'check': (
        '<circle cx="12" cy="12" r="8.6"/>'
        '<path d="M8.4 12.4l2.6 2.6 4.7-5.3"/>'
    ),
    # 处理中：圆 + 时钟指针
    'clock': (
        '<circle cx="12" cy="12" r="8.6"/>'
        '<path d="M12 7.4V12l3.3 2"/>'
    ),
    # 已失效：三角 + 感叹号
    'warning': (
        '<path d="M12 4.2l8.6 15.2H3.4L12 4.2z"/>'
        '<path d="M12 9.8v3.6"/>'
        '<circle cx="12" cy="16.4" r="1" fill="%C%" stroke="none"/>'
    ),
    # 已拒绝：圆 + 叉
    'close': (
        '<circle cx="12" cy="12" r="8.6"/>'
        '<path d="M9.2 9.2l5.6 5.6M14.8 9.2l-5.6 5.6"/>'
    ),
    # 退回 / 售后：左箭头
    'refund': (
        '<path d="M13 6.6L8 11.6l5 5"/>'
        '<path d="M8 11.6h11.5"/>'
    ),
    # 转让中：双向箭头
    'transferring': (
        '<path d="M4 9.2h15"/>'
        '<path d="M15.4 5.6L19 9.2l-3.6 3.6"/>'
        '<path d="M20 14.8H5"/>'
        '<path d="M8.6 11.2L5 14.8l3.6 3.6"/>'
    ),
    # 已转赠：箭头 + 勾
    'transferred': (
        '<path d="M3.6 12h9.2"/>'
        '<path d="M9 8.4L12.6 12 9 15.6"/>'
        '<path d="M14.6 15.6l2.1 2.1 4.1-4.2"/>'
    ),
    # 待付款：钱包
    'wallet': (
        '<rect x="3" y="6" width="18" height="13" rx="2.5"/>'
        '<path d="M3 10.4h18"/>'
        '<circle cx="16.6" cy="14.6" r="1" fill="%C%" stroke="none"/>'
    ),
    # 公众号：气泡 + 两点
    'officialAccount': (
        '<path d="M20.6 12.6c0 3.5-3.8 6.3-8.6 6.3-1 0-2-.1-2.9-.4L4 20.4l1-2.8c-1.4-1.2-2.2-2.9-2.2-4.9 0-3.5 3.8-6.3 8.6-6.3s9.2 2.8 9.2 6.2z"/>'
        '<circle cx="9" cy="12.4" r="1" fill="%C%" stroke="none"/>'
        '<circle cx="15" cy="12.4" r="1" fill="%C%" stroke="none"/>'
    ),
    # 客服：耳机
    'service': (
        '<path d="M5 13.6v-1.2a7 7 0 0 1 14 0v1.2"/>'
        '<rect x="3.4" y="13" width="3.6" height="6" rx="1.7"/>'
        '<rect x="17" y="13" width="3.6" height="6" rx="1.7"/>'
        '<path d="M19.4 19v.6a3 3 0 0 1-3 3H14"/>'
    ),
    # 黑卡：卡片 + 三尖皇冠（左低-中高-右低，y 越小越高）
    'blackCard': (
        '<rect x="2.5" y="6.5" width="19" height="12" rx="2.5"/>'
        '<path d="M6.6 12.2l1.3-4.2 2.2 2.1 1.9-2.1 1.3 4.2"/>'
    ),
    # 用户：头 + 肩弧。tabBar「我的」用；与 ticket / signup 同一 24 网格、同一线宽
    'user': (
        '<circle cx="12" cy="8" r="3.2"/>'
        '<path d="M5 20.2c0-3.6 3.1-6 7-6s7 2.4 7 6"/>'
    ),
}

# ============================================================
# tabBar 图标（2026-10-19 新增）
# ============================================================
# 为什么单独出这一套：原生 tabBar 只吃**位图文件**，不能吃 CSS 变量，
# 颜色只能烧进像素；而旧的三张 active 图是 10-09 的珊瑚红，
# 与「红只给价格 / 主 CTA / 优惠」的定调冲突（稿子 S1：选中态 = 墨色）。
# 这里用同一份 BODIES 重出，保证图形语言与 20 个线性图标一致。
#
# 尺寸 81×81 是微信官方推荐值（27pt @3x），比 icons-build 的 96 小一号：
# tabBar 图标不会被放大展示，81 已足够锐利，且 6 张图合计更省主包体积。
TABBAR_SIZE = 81
TABBAR_DIR = os.path.join(MINIAPP, 'assets', 'tabbar')
# 文件名后缀 → 色值：空后缀 = 未选中（ink-3）/ -active = 选中（ink）
TABBAR_STATES = (('', '#8A8078'), ('-active', '#14110F'))
TABBAR_NAMES = ('ticket', 'signup', 'user')

HTML = '''<!doctype html><html><head><meta charset="utf-8"><style>
*{margin:0;padding:0}html,body{width:%(w)spx;height:%(h)spx;overflow:hidden}
body{display:flex;align-items:center;justify-content:center;background:transparent}
svg{display:block}
</style></head><body>%(svg)s</body></html>'''


def svg_of(body, color, size=SIZE):
    """把图形包成完整 SVG；%C% 占位替换成当前色（实心点/圆用）。"""
    b = body.replace('%C%', color)
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 24 24" '
        'fill="none" stroke="%s" stroke-width="2" stroke-linecap="round" '
        'stroke-linejoin="round">%s</svg>' % (size, size, color, b)
    )


def render(name, body, color, out_png, size=SIZE):
    """SVG → HTML → Chrome 截图 → PNG。

    ⚠️ 中间 HTML 一律落在 BUILD，**不跟着 png 走**：
    tabBar 的 png 直接写进 miniapp/assets，若把 .html 也写在那里，
    会被打进小程序主包（无意义体积，且 tools 会当成静态资源）。
    """
    svg = svg_of(body, color, size)
    html = HTML % {'w': size, 'h': size, 'svg': svg}
    html_path = os.path.join(BUILD, '_tmp_%s_%dx%d.html' % (name, size, size))
    with io.open(html_path, 'w', encoding='utf-8') as f:
        f.write(html)
    cmd = [
        CHROME,
        '--headless=new', '--no-sandbox', '--disable-gpu',
        '--hide-scrollbars',
        '--default-background-color=00000000',   # 关键：透明底，否则反白图标带白方块
        '--force-device-scale-factor=1',
        '--window-size=%d,%d' % (size, size),
        '--screenshot=' + out_png,
        'file:///' + html_path.replace('\\', '/'),
    ]
    r = subprocess.run(cmd, capture_output=True, timeout=60)
    return r.returncode == 0 and os.path.exists(out_png)


def main():
    os.makedirs(BUILD, exist_ok=True)
    ok = fail = 0
    for name, body in BODIES.items():
        for tone, color in TONES.items():
            png = os.path.join(BUILD, '%s-%s.png' % (name, tone))
            if render(name, body, color, png):
                ok += 1
            else:
                fail += 1
                print('FAIL', name, tone)
    print('rendered ok=%d fail=%d' % (ok, fail))

    # ---------- tabBar 图标（81×81，两态） ----------
    os.makedirs(TABBAR_DIR, exist_ok=True)
    tb_ok = tb_fail = 0
    for name in TABBAR_NAMES:
        for suffix, color in TABBAR_STATES:
            png = os.path.join(TABBAR_DIR, name + suffix + '.png')
            if render(name, BODIES[name], color, png, TABBAR_SIZE):
                tb_ok += 1
            else:
                tb_fail += 1
                print('FAIL tabbar', name, suffix)
    print('tabbar ok=%d fail=%d' % (tb_ok, tb_fail))

    # base64 → 生成 JS
    n_icon = len(BODIES)
    lines = [
        '/* 本文件由 scripts/gen_icons.py 自动生成，请勿手改。',
        ' * %d 个图标 × %d tone = %d 张 96×96 PNG（@3x）的 base64 data URI。'
        % (n_icon, len(TONES), n_icon * len(TONES)),
        ' * 为什么用 PNG 而不是 SVG：小程序 <image> 在 Android X5 上会把 SVG data URI',
        ' * 按低分辨率光栅化，线条发虚；PNG 两端一致且锐利。',
        ' * 重新生成：python scripts/gen_icons.py',
        ' */',
        "'use strict'",
        '',
        'var SRC = {',
    ]
    for name, body in BODIES.items():
        for tone in TONES:
            png = os.path.join(BUILD, '%s-%s.png' % (name, tone))
            with io.open(png, 'rb') as f:
                b64 = base64.b64encode(f.read()).decode('ascii')
            lines.append("  '%s|%s': 'data:image/png;base64,%s'," % (name, tone, b64))
    lines.append('}')
    lines.append('')
    lines.append('module.exports = SRC')
    out_js = os.path.join(MINIAPP, 'constants', 'icons.generated.js')
    with io.open(out_js, 'w', encoding='utf-8', newline='') as f:
        f.write('\n'.join(lines))
    print('written', out_js, os.path.getsize(out_js), 'bytes')


if __name__ == '__main__':
    main()
