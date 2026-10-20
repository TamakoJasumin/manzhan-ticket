# -*- coding: utf-8 -*-
"""生成「手绘 vs Lucide vs Tabler」并排对比页（自包含 HTML，无外部依赖）。"""
import io, os, re, importlib.util

HERE = os.path.dirname(os.path.abspath(__file__))
SVG_DIR = os.path.join(HERE, 'svg')
OUT = os.path.join(os.path.dirname(os.path.dirname(HERE)), '.workbuddy', 'tmp', 'icons-compare.html')

# 从 gen_icons.py 取当前手绘图形源（2026-10-20 起改名为 BODIES_OWN，作对比页的「旧版」列）
spec = importlib.util.spec_from_file_location('gen_icons', os.path.join(HERE, 'gen_icons.py'))
gen = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gen)
BODIES = gen.BODIES_OWN

LABELS = {
    'ticket': '票券', 'order': '订单', 'cart': '购物车', 'realname': '实名',
    'pass': '通行证', 'volunteer': '志愿者', 'coupon': '优惠券', 'redeem': '兑换码',
    'transfer': '领取转让', 'signup': '报名', 'all': '全部', 'check': '已完成',
    'clock': '处理中', 'warning': '已失效', 'close': '已拒绝', 'refund': '退回/售后',
    'transferring': '转让中', 'transferred': '已转赠', 'wallet': '待付款',
    'officialAccount': '公众号', 'service': '客服', 'blackCard': '黑卡', 'user': '我的',
}

INK = '#14110F'
INK3 = '#8A8078'


def body_of(svg_text):
    """抽出 <svg> 内部节点，去掉 Tabler 的透明底 path 与 class/属性噪音。"""
    m = re.search(r'<svg[^>]*>(.*)</svg>', svg_text, re.S)
    inner = m.group(1) if m else ''
    inner = re.sub(r'<path[^>]*stroke="none"[^>]*/>', '', inner)
    # 清掉节点上的 currentColor / class（外层统一给色）
    inner = inner.replace('stroke="currentColor"', '')
    return inner.strip()


def wrap(body, color, size):
    """统一包装：24 网格 / stroke 2 / round，与项目既有规范一致。"""
    b = body.replace('%C%', color)
    return (
        '<svg width="%d" height="%d" viewBox="0 0 24 24" fill="none" stroke="%s" '
        'stroke-width="2" stroke-linecap="round" stroke-linejoin="round">%s</svg>'
        % (size, size, color, b)
    )


rows = []
missing = []
for key, body in BODIES.items():
    cells = {'own': body}
    for lib in ('lucide', 'tabler'):
        p = os.path.join(SVG_DIR, '%s.%s.svg' % (key, lib))
        if os.path.exists(p):
            cells[lib] = body_of(io.open(p, encoding='utf-8').read())
        else:
            cells[lib] = None
            missing.append('%s/%s' % (key, lib))
    rows.append((key, cells))

SIZES = (20, 24, 32)  # 对应实际使用的 40/48/64rpx

def cell(html, tone=INK):
    if not html:
        return '<div class="na">未取到</div>'
    return ''.join(
        '<span class="ic">%s</span>' % wrap(html, tone, s) for s in SIZES
    )

TRS = []
for key, c in rows:
    TRS.append(
        '<tr><td class="k"><b>%s</b><i>%s</i></td><td>%s</td><td>%s</td><td>%s</td>'
        '<td class="big">%s</td><td class="big">%s</td></tr>'
        % (key, LABELS.get(key, ''), cell(c['own']), cell(c['lucide']), cell(c['tabler']),
           wrap(c['lucide'], INK, 48) if c['lucide'] else '', wrap(c['tabler'], INK, 48) if c['tabler'] else '')
    )

# 第二块：实际语境 —— 我的页服务列表（20px 灰 icon + 文字），看整体协调
LIST_KEYS = ['realname', 'pass', 'coupon', 'redeem', 'officialAccount', 'service']
def menu_html(src):
    items = ''.join(
        '<div class="mi">%s<span>%s</span><em>›</em></div>' % (
            wrap(rows[[k for k, _ in rows].index(k)][1][src], INK3, 20), LABELS[k])
        for k in LIST_KEYS if rows[[r[0] for r in rows].index(k)][1][src])
    return '<div class="menu">%s</div>' % items

HTML = u"""<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<title>图标源对比 · 手绘 vs Lucide vs Tabler</title>
<style>
*{margin:0;padding:0;box-sizing:border-box}
body{background:#FAF7F2;color:#14110F;padding:40px 32px 80px;
  font:14px/1.5 -apple-system,"PingFang SC","Microsoft YaHei",sans-serif}
h1{font-size:22px;letter-spacing:-.02em;margin-bottom:6px}
.sub{color:#8A8078;font-size:12px;margin-bottom:28px}
.sub code{background:#EDE7DE;padding:1px 5px;border-radius:4px;font-size:11px}
table{border-collapse:separate;border-spacing:0;width:100%;max-width:1180px;
  background:#fff;border:1.5px solid #14110F;border-radius:14px;overflow:hidden}
th{background:#14110F;color:#FAF7F2;font-size:11px;font-weight:600;letter-spacing:.08em;
  padding:10px 12px;text-align:left}
td{padding:9px 12px;border-bottom:1px solid #EDE7DE;vertical-align:middle}
tr:last-child td{border-bottom:none}
td.k{width:132px}
td.k b{display:block;font-size:12px;font-family:ui-monospace,Consolas,monospace;font-weight:600}
td.k i{color:#8A8078;font-style:normal;font-size:11px}
.ic{display:inline-flex;margin-right:10px;vertical-align:middle}
.ic:last-child{margin-right:0}
td.big{width:64px}
.na{color:#C9BEB2;font-size:11px}
.menus{display:flex;gap:32px;margin-top:16px;flex-wrap:wrap}
.menus>div{flex:1;min-width:260px;max-width:320px}
.menus h3{font-size:12px;color:#8A8078;font-weight:600;margin-bottom:8px;letter-spacing:.05em}
.menu{background:#fff;border:1.5px solid #14110F;border-radius:14px;overflow:hidden;
  box-shadow:0 4px 0 #14110F}
.mi{display:flex;align-items:center;gap:10px;padding:13px 14px;border-bottom:1px solid #EDE7DE;
  font-size:14px}
.mi:last-child{border-bottom:none}
.mi span{flex:1}
.mi em{color:#C9BEB2;font-style:normal}
</style></head><body>
<h1>图标源对比</h1>
<p class="sub">每格三个尺寸 = 实际使用的 40 / 48 / 64rpx（20 / 24 / 32px）。判断标准是<b>最小那档</b>是否还能认出来。
第 5、6 列是 48px 放大，看曲线细节。图形源：<code>gen_icons.py</code> / <code>lucide-static 1.59.0</code> / <code>@tabler/icons 3.49.0</code></p>
<table>
<tr><th>key</th><th>当前（手绘）</th><th>Lucide</th><th>Tabler</th><th>L 放大</th><th>T 放大</th></tr>
__ROWS__
</table>

<h1 style="margin-top:56px">放进真实语境看</h1>
<p class="sub">「我的」页服务列表：20px 弱化灰图标 + 文字。这一屏最能暴露「图形语言是否统一」。</p>
<div class="menus">
  <div><h3>当前（手绘）</h3>__MENU_OWN__</div>
  <div><h3>Lucide</h3>__MENU_LUCIDE__</div>
  <div><h3>Tabler</h3>__MENU_TABLER__</div>
</div>
</body></html>"""

HTML = (HTML
        .replace('__ROWS__', '\n'.join(TRS))
        .replace('__MENU_OWN__', menu_html('own'))
        .replace('__MENU_LUCIDE__', menu_html('lucide'))
        .replace('__MENU_TABLER__', menu_html('tabler')))

os.makedirs(os.path.dirname(OUT), exist_ok=True)
io.open(OUT, 'w', encoding='utf-8').write(HTML)
print('written', OUT)
print('missing:', missing or 'none')
