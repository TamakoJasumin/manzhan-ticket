# -*- coding: utf-8 -*-
"""
生成 23 个线性图标的 PNG，并用 Chrome 渲染成 96×96（@3x），base64 后写 icons.generated.js。

## 图形源（2026-10-20 换源）
原来是手写 path 拼的近似图形（BODIES_OWN），生硬是必然 —— 不是渲染问题，是画得不对。
现在改为 **Lucide 1.59.0（ISC）**，图形源 vendor 在 `scripts/vendor/lucide/`：
- 24×24 viewBox、stroke-width 2、round cap/join、内容边距 2px，与本项目的图标规范逐项一致
- 离线可复现：不联网、不随上游版本漂移；换图形只改 `LUCIDE` 映射或替换 vendor 文件

`BODIES_OWN` 原样保留，通过 `ICON_SOURCE=own` 可整体回退；`LUCIDE[key] = None` 可单点回退。

## 为什么仍然输出 PNG 而不是 SVG
小程序 `<image>` 加载 `data:image/svg+xml;base64,...` 时：
- iOS WKWebView：矢量渲染，清晰；
- Android X5：按**固定低分辨率光栅化**再缩放，线条发虚、边缘锯齿 ——
  用户反馈的「图标非常粗糙」主要来自这里，而不是 path 画得不好。

PNG 是位图，两端表现一致；96×96 对应 32pt 显示尺寸的 3 倍超采样，
缩到 40rpx（20pt）时线条依然锐利。

## 线宽为什么由模板统一给
`lucide_body()` 只抽几何属性（GEOM_ATTRS 白名单），**丢弃节点级 stroke-width**，
最终 SVG 的 stroke-width 一律由 `svg_of()` 给 2 —— 这是 23 个图标「图形语言统一」的硬约束。

## 产物
scripts/icons-build/*.png         96×96 透明 PNG（tone × 23 icon）
manzhan-miniapp/assets/tabbar/*.png   81×81 tabBar 两态（不进 generated.js）
manzhan-miniapp/constants/icons.generated.js   每 key 每 tone 一条 base64 data URI
"""
import base64
import io
import os
import struct
import subprocess
import xml.etree.ElementTree as ET

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MINIAPP = os.path.join(os.path.dirname(REPO), 'manzhan-miniapp')
BUILD = os.path.join(REPO, 'scripts', 'icons-build')
CHROME = os.environ.get(
    'CHROME_HEADLESS',
    'C:/Users/Admin/AppData/Local/ms-playwright/chromium_headless_shell-1208/'
    'chrome-headless-shell-win64/chrome-headless-shell.exe',
)

SIZE = 96  # @3x for 32pt

# ============================================================
# 色阶与「实际生成哪几档」
# ============================================================
# 全部可用色阶：与 manzhan-miniapp/constants/icons.js 的 TONES 对齐。
# tabBar 也取这里，避免第二份色值字面量（PNG 的像素里没有 CSS 变量，
# 这是唯一无法用变量消除的重复）。
PALETTE = {
    'ink': '#14110F',
    'ink-3': '#8A8078',
    'primary': '#FF4D57',
    'inverse': '#FAF7F2',
}

# 实际渲染的 tone（顺序 = generated.js 的 key 顺序）。
# 「生成哪些」与「色值多少」是两件事，故与 PALETTE 分开。
# 2026-10-20：全站 mz-icon 的 4 个调用点全是 tone="ink"，其余三档是死数据，
# 故从 4 档收到 1 档（92 张 → 23 张，generated.js 267KB → 约 65KB）。
# 恢复多档：改回 ('ink', 'ink-3', 'primary', 'inverse') 重跑即可，其余代码不用动。
TONES = ('ink',)

# ============================================================
# 图形源开关
# ============================================================
# lucide：读 scripts/vendor/lucide/<lucide-name>.svg（离线、可复现、可审计）
# own   ：读本文件下方的 BODIES_OWN（2026-10-19 手绘版，保留作回退）
SOURCE = os.environ.get('ICON_SOURCE', 'lucide').strip().lower()
VENDOR = os.path.join(REPO, 'scripts', 'vendor', 'lucide')
VENDOR_VERSION = '1.59.0'  # 须与 scripts/vendor/lucide/VERSION 一致

# key → Lucide 名。值写 None = 该 key 单独保留手绘（单点回退，不用整体切源）
LUCIDE = {
    'ticket': 'ticket',
    'order': 'file-text',
    'cart': 'shopping-cart',
    'realname': 'id-card',
    'pass': 'badge-check',
    'volunteer': 'handshake',
    'coupon': 'ticket-percent',
    'redeem': 'gift',
    'transfer': 'arrow-down-to-line',
    'signup': 'clipboard-list',
    'all': 'layout-grid',
    'check': 'circle-check',
    'clock': 'clock',
    'warning': 'triangle-alert',
    'close': 'circle-x',
    'refund': 'undo-2',
    'transferring': 'arrow-left-right',
    'transferred': 'forward',
    'wallet': 'wallet',
    'officialAccount': 'message-circle-more',
    'service': 'headset',
    'blackCard': 'crown',
    'user': 'user',
    'navigation': 'navigation',
}

# ============================================================
# 手绘图形源（2026-10-19；2026-10-20 起降级为「回退源」）
# ============================================================
# 只放 <svg> 内部节点，stroke 属性由模板统一加。
# %C% 占位符在 svg_of() 里替换成当前色（实心点/圆用：零长度 path 依赖 linecap，渲染不稳定）。
# ICON_SOURCE=own 时整体使用本字典；LUCIDE[key] = None 时该 key 单独使用本字典。
BODIES_OWN = {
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
    # 导航：纸飞机指北针（Lucide navigation 的几何，回退手绘源用）
    'navigation': (
        '<polygon points="3 11 22 2 13 21 11 13 3 11"/>'
    ),
}

# ============================================================
# tabBar 图标（2026-10-19 新增）
# ============================================================
# 为什么单独出这一套：原生 tabBar 只吃**位图文件**，不能吃 CSS 变量，
# 颜色只能烧进像素；而旧的三张 active 图是 10-09 的珊瑚红，
# 与「红只给价格 / 主 CTA / 优惠」的定调冲突（稿子 S1：选中态 = 墨色）。
# 这里用同一份图形源重出，保证图形语言与图标本体一致。
#
# 尺寸 81×81 是微信官方推荐值（27pt @3x），比 icons-build 的 96 小一号：
# tabBar 图标不会被放大展示，81 已足够锐利，且 6 张图合计更省主包体积。
TABBAR_SIZE = 81
TABBAR_DIR = os.path.join(MINIAPP, 'assets', 'tabbar')
# 文件名后缀 → 色值：空后缀 = 未选中（ink-3）/ -active = 选中（ink）。
# 色值取自 PALETTE，不写字面量；tabBar 的两态色**不受 TONES 裁剪影响**。
TABBAR_STATES = (('', PALETTE['ink-3']), ('-active', PALETTE['ink']))
TABBAR_NAMES = ('ticket', 'signup', 'user')

# ============================================================
# Lucide 图形源抽取
# ============================================================
# 只保留几何属性。class / stroke="currentColor" / fill / style / 节点级 stroke-width
# 一律不进最终 SVG —— 线宽必须由 svg_of() 统一给，这是 23 个图标图形语言一致的硬约束。
# 白名单优于黑名单：黑名单漏一个就是「整图被 fill 成实心」这种灾难性错误。
GEOM_ATTRS = ('d', 'cx', 'cy', 'r', 'x', 'y', 'width', 'height',
              'rx', 'ry', 'points', 'x1', 'y1', 'x2', 'y2')
NODE_TAGS = ('path', 'circle', 'rect', 'line', 'polyline', 'polygon', 'ellipse')


def lucide_body(lucide_name):
    """从 vendor 的 Lucide SVG 抽出可复用的内部节点串。

    lucide_name 是 Lucide 图标名（不含 .svg），如 'badge-check'。
    返回值不含任何 stroke/fill 属性，颜色与线宽由 svg_of() 统一注入。

    失败一律 SystemExit —— 宁可构建中断，也不产出空 body：
    空 body 会渲成全透明 PNG，页面表现为「白框」且控制台无错，是最坏的静默失败。
    """
    path = os.path.join(VENDOR, lucide_name + '.svg')
    if not os.path.exists(path):
        raise SystemExit('[icons] 缺少 vendor 文件：%s（先按 vendor/README 下载图形源）' % path)

    root = ET.parse(path).getroot()
    if root.get('viewBox') != '0 0 24 24':
        raise SystemExit('[icons] viewBox 不是 0 0 24 24：%s' % path)

    parts = []
    for el in root:
        tag = el.tag.rsplit('}', 1)[-1]  # 去掉 {http://www.w3.org/2000/svg} 前缀
        if tag not in NODE_TAGS:
            continue  # 顺手滤掉 title / desc / 注释
        # 透明底 / 描边抑制的占位节点必须丢：白名单会留下 d、却丢掉 fill="none"，
        # 渲染出来就是一个巨大实心黑方块（Tabler 的 M0 0h24v24H0z 正是这种）。
        if el.get('stroke') == 'none' or el.get('fill') == 'none':
            continue
        attrs = ' '.join('%s="%s"' % (k, v) for k, v in el.attrib.items() if k in GEOM_ATTRS)
        parts.append('<%s %s/>' % (tag, attrs))

    if not parts:
        raise SystemExit('[icons] 没抽到任何节点：%s' % path)
    return ''.join(parts)


def resolve_bodies(source):
    """按 SOURCE 组装 key → 内部节点串。

    source='own'    → 整体用 BODIES_OWN（手绘回退）
    source='lucide' → 用 LUCIDE 映射读 vendor；映射值为 None 的 key 单点回退手绘

    不变量：LUCIDE 与 BODIES_OWN 的 key 集必须相等。加 key 时两边都要加，
    漏一边会在这里直接失败，而不是留一个渲染成白框的 key。
    """
    if source == 'own':
        bodies = dict(BODIES_OWN)
    elif source == 'lucide':
        bodies = {}
        for key, lname in LUCIDE.items():
            bodies[key] = BODIES_OWN[key] if lname is None else lucide_body(lname)
    else:
        raise SystemExit("[icons] SOURCE 只能是 'lucide' 或 'own'，收到：%r" % source)

    if set(bodies) != set(BODIES_OWN):
        raise SystemExit('[icons] key 集不一致：%s' % sorted(set(bodies) ^ set(BODIES_OWN)))
    return bodies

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
    # 先删目标文件：Chrome 失败时若旧文件还在，会被误判为成功。
    # tabBar 的 png 是入库二进制，这条对它是必须的 —— 否则「ok=6 fail=0」是假阳性。
    if os.path.exists(out_png):
        os.remove(out_png)

    r = subprocess.run(cmd, capture_output=True, timeout=60)
    if not (r.returncode == 0 and os.path.exists(out_png)):
        return False

    # 尺寸断言：--window-size 在个别机器上会被忽略，输出成默认视口（800×600）
    with open(out_png, 'rb') as f:
        head = f.read(24)
    w, h = struct.unpack('>II', head[16:24])
    if (w, h) != (size, size):
        print('BAD SIZE', out_png, w, h)
        return False

    # 全透明的空图约 300B；抽到空 body 时体积会异常小
    return os.path.getsize(out_png) > 600


def main():
    os.makedirs(BUILD, exist_ok=True)
    # 清掉上一次的中间产物：残留的旧 tone 图会被误当成「本次产物」。
    # 只清 png / html，不碰其它东西（BUILD 是纯产物目录）。
    for f in os.listdir(BUILD):
        if f.endswith(('.png', '.html')):
            os.remove(os.path.join(BUILD, f))

    bodies = resolve_bodies(SOURCE)
    print('source=%s keys=%d tones=%d' % (SOURCE, len(bodies), len(TONES)))

    ok = fail = 0
    for name, body in bodies.items():
        for tone in TONES:
            png = os.path.join(BUILD, '%s-%s.png' % (name, tone))
            if render(name, body, PALETTE[tone], png):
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
            if render(name, bodies[name], color, png, TABBAR_SIZE):
                tb_ok += 1
            else:
                tb_fail += 1
                print('FAIL tabbar', name, suffix)
    print('tabbar ok=%d fail=%d' % (tb_ok, tb_fail))

    # 有失败项就不写 generated.js：半套图标比旧图标更糟（新旧混杂，页面会白框）
    if fail or tb_fail:
        raise SystemExit('[icons] 有渲染失败项，拒绝写出 generated.js')

    # base64 → 生成 JS
    n_icon = len(bodies)
    src_note = (
        'Lucide %s（ISC，scripts/vendor/lucide/）' % VENDOR_VERSION
        if SOURCE == 'lucide' else 'gen_icons.py 的手绘 BODIES_OWN'
    )
    lines = [
        '/* 本文件由 scripts/gen_icons.py 自动生成，请勿手改。',
        ' * %d 个图标 × %d tone = %d 张 %d×%d PNG（@3x）的 base64 data URI；图形源：%s。'
        % (n_icon, len(TONES), n_icon * len(TONES), SIZE, SIZE, src_note),
        ' * 为什么用 PNG 而不是 SVG：小程序 <image> 在 Android X5 上会把 SVG data URI',
        ' * 按低分辨率光栅化，线条发虚；PNG 两端一致且锐利。',
        ' * 重新生成：python scripts/gen_icons.py（ICON_SOURCE=own 可整体回退手绘）',
        ' */',
        "'use strict'",
        '',
        'var SRC = {',
    ]
    for name in bodies:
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
