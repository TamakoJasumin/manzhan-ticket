# -*- coding: utf-8 -*-
"""
按「票根体系」新 UI 重新生成封面图与 Banner 图（2026-10-19）。

## 为什么重做
旧图是渐变海报（橙红 / 蓝紫 / 品红），与 B0 之后确定的视觉语言完全无关：
新 UI 是「墨底 + 纸感 + 1.5px 墨线 + 硬投影 + 酸黄强调」，
图片继续用渐变会让列表里的每张卡都像贴了一张外来海报。

## 设计口径（与 UI-SCREENS.html 的 CSS 海报同源）
- 底色统一深墨 #14110F，叠加细网格（对应稿里的 24px grid）
- 标题/副标题用纸色 #FAF7F2，靠字重与字距分层，不靠渐变
- 每张图只给一个主题强调色，用于：顶部 kicker、左侧/底部细条、装饰圆点
- 强调色只从票根色板取（acid / coral / 成功绿 / warn 橙 + 少量冷色用于冬/星海主题）

## 尺寸（必须与小程序容器严格一致，否则 aspectFill 会裁掉主体）
- 封面 cover：750 × 1000（3:4）—— 列表缩略图 152×200rpx、横滑卡 296×394rpx
- Banner banner：1372 × 528（≈2.6:1）—— 首页容器 686×264rpx
  标题组放在底部安全区（scrim 覆盖范围内），避免被上下裁切

## 产物
scripts/images/ui/{cover,banner}/202610/，由运维拷入 uploads/ 对应目录，
再走管理端上传 + 更新接口换掉数据库里的 image_url / cover_url（不改库）。
"""
import os
import sys

from PIL import ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from gen_demo_png import BOLD, REG, font, hx, overlay, text, circle, rrect, comp, tri

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_COVER = os.path.join(REPO, 'scripts', 'images', 'ui', 'cover')
OUT_BANNER = os.path.join(REPO, 'scripts', 'images', 'ui', 'banner')

# ---- 票根体系色板 ----
INK = (20, 17, 15)          # #14110F
PAPER = (250, 247, 242)     # #FAF7F2
ACID = (217, 247, 60)       # #D9F73C 全站唯一强调色
CORAL = (255, 77, 87)       # #FF4D57 价格/行动
GREEN = (74, 222, 128)      # 成功/核验
ORANGE = (255, 138, 76)     # warn 暖
ICE = (127, 212, 255)       # 冬/星海冷色
PINK = (255, 179, 230)      # Coser
GOLD = (255, 209, 102)      # 国风
GREY = (138, 128, 120)      # 往届/已下线

W_COVER, H_COVER = 750, 1000
W_BANNER, H_BANNER = 1372, 528


def draw_grid(d, w, h, step=24, alpha=0.055):
    """细网格纹理：直接画在同一图层上（对应稿里的 24px grid）。

    ⚠️ 传进来的 d 必须是 ImageDraw.Draw 的返回值 —— gen_demo_png 的
    rrect/circle 第一个参数都是 draw 对象，不是 Image，否则会
    AttributeError: 'Image' object has no attribute 'rounded_rectangle'。
    """
    for x in range(0, w, step):
        rrect(d, x, 0, 1, h, PAPER, alpha)
    for y in range(0, h, step):
        rrect(d, 0, y, w, 1, PAPER, alpha)


def build_cover(accent, kicker, title, sub, flags=True):
    """3:4 封面：顶部 kicker + 中部装饰 + 底部标题组。"""
    base = overlay((W_COVER, H_COVER))
    d = ImageDraw.Draw(base)
    draw_grid(d, W_COVER, H_COVER)

    # 顶部主题色细条（全宽 10px，是「这套系统」的记号）
    rrect(d, 0, 0, W_COVER, 10, accent, 1.0)

    # kicker
    text(d, 48, 58, kicker, font(BOLD, 26), PAPER, 0.62)

    # 中部装饰：半透明大圆 + 主题色小圆，不做渐变
    circle(d, 590, 290, 175, PAPER, 0.07)
    circle(d, 640, 215, 24, accent, 0.85)
    circle(d, 120, 470, 150, PAPER, 0.05)
    circle(d, 690, 520, 14, accent, 0.55)

    # 票根装饰块（斜置白描边方块，呼应「票」；rotate 后必须重绑 draw）
    tk = overlay((W_COVER, H_COVER))
    td = ImageDraw.Draw(tk)
    rrect(td, 470, 585, 180, 120, PAPER, 0.14, radius=14)
    circle(td, 560, 645, 16, accent, 0.55)
    tk = tk.rotate(-10, center=(560, 645))
    base = comp(base, tk)
    d = ImageDraw.Draw(base)

    if flags:
        # 顶部彩旗：主题色 + 白，间隔 4 个一轮
        x0, step, tw, th = 48, 62, 36, 30
        for i in range(11):
            x = x0 + i * step
            if i % 4 == 1:
                tri(d, [(x, 88), (x + tw, 88), (x + tw / 2, 88 + th)], accent, 0.55)
            else:
                tri(d, [(x, 88), (x + tw, 88), (x + tw / 2, 88 + th)], PAPER, 0.22)

    # 底部标题组（安全区：被 scrim 覆盖，不会被裁）
    text(d, 48, 742, title, font(BOLD, 54), PAPER, 1.0)
    text(d, 48, 800, sub, font(REG, 26), PAPER, 0.72)
    rrect(d, 48, 842, 108, 8, accent, 1.0)
    text(d, W_COVER - 110, 858, '2026', font(BOLD, 30), PAPER, 0.34)

    return base


def build_banner(accent, kicker, title, sub):
    """2.6:1 Banner：左下标题组 + 右侧主题色竖条。"""
    base = overlay((W_BANNER, H_BANNER))
    d = ImageDraw.Draw(base)
    draw_grid(d, W_BANNER, H_BANNER)

    # 右侧主题色竖条（宽 12px 全高）
    rrect(d, W_BANNER - 12, 0, 12, H_BANNER, accent, 1.0)

    # 装饰
    circle(d, 1150, 120, 125, PAPER, 0.06)
    circle(d, 1200, 350, 20, accent, 0.75)
    circle(d, 980, 430, 12, accent, 0.45)

    # 票根装饰块
    tk = overlay((W_BANNER, H_BANNER))
    td = ImageDraw.Draw(tk)
    rrect(td, 880, 250, 150, 100, PAPER, 0.13, radius=12)
    circle(td, 955, 300, 14, accent, 0.5)
    tk = tk.rotate(-10, center=(955, 300))
    base = comp(base, tk)
    d = ImageDraw.Draw(base)

    # kicker + 标题组（压在底部 1/3，避开 scrim 顶部）
    text(d, 56, 176, kicker, font(BOLD, 24), PAPER, 0.6)
    text(d, 56, 306, title, font(BOLD, 52), PAPER, 1.0)
    text(d, 56, 356, sub, font(REG, 24), PAPER, 0.72)
    rrect(d, 56, 396, 96, 7, accent, 1.0)
    text(d, W_BANNER - 130, 420, '2026', font(BOLD, 26), PAPER, 0.3)

    return base


# ==================== 数据（标题文案与 DB 一致，强调色按主题） ====================
# (文件名, accent, kicker, title, sub)
COVERS = [
    ('event-01', CORAL, 'COMIC CON 2026', '夏日漫展·幻境嘉年华', '两天展期 · 一票通行 · 含限定周边'),
    ('event-02', ICE, 'INDOOR POP-UP', '冬日漫展·星光剧场', '室内场馆 · 小而精的主题快闪'),
    ('event-11', PINK, 'SPRING CARNIVAL', '春日樱见·漫展嘉年华', '三天展期 · 全票种在售'),
    ('event-12', GOLD, 'GUOFENG EXPO', '国风动漫嘉年华', '上海站 · 摊位与票务同步开放'),
    ('event-13', ICE, 'WARM-UP', '冬季漫展·预热场', '草稿态 · 尚未开售'),
    ('event-14', ICE, 'REVIEWING', '星海漫展', '待审核 · 暂不可购票'),
    ('event-15', ORANGE, 'ARCHIVED', '秋季漫展', '已下架 · 历史存档'),
    ('event-16', GREY, 'ARCHIVE 2025', '夏日漫展·第六届', '往届存档 · 已结束'),
    ('event-17', GREY, 'ARCHIVE 2025', '冬日快闪', '往届存档 · 已结束'),
    ('event-18', GREY, 'ARCHIVE 2025', '春日漫展', '往届存档 · 已结束'),
    ('event-19', GREY, 'ARCHIVE 2025', '跨年特别场', '往届存档 · 已结束'),
]

BANNERS = [
    ('banner-01', ACID, 'COMIC CON · CHENGDU', '夏日漫展·幻境嘉年华', '两天展期 · 一票通行 · 含限定周边'),
    ('banner-02', ICE, 'WINTER THEATRE', '冬日漫展·星光剧场', '室内场馆 · 小而精的主题快闪'),
    ('banner-03', GREEN, 'REAL-NAME ENTRY', '现场实名核验入场须知', '一票一证 · 请携带证件原件'),
    ('banner-04', PINK, 'COSER GROUP', 'Coser 团体报名通道已开启', '组队报名 · 名额有限'),
    ('banner-11', PINK, 'SPRING CARNIVAL', '春日樱见·漫展嘉年华', '三天展期 · 全票种在售'),
    ('banner-12', GOLD, 'BOOTH RECRUIT', '国风动漫嘉年华·摊位招募', '摊主申请 · 名额有限'),
    ('banner-13', PINK, 'TICKET NOTICE', '春日樱见·购票须知', '退改规则 · 请在购票前阅读'),
    ('banner-14', GREY, 'ARCHIVE', '往届回顾', '已下线 · 仅存档'),
    ('banner-15', ACID, 'PLATFORM PICKS', '平台活动精选', '外链跳转演示位'),
    ('banner-16', PINK, 'ENTRY NOTICE', '春日樱见·入场核验须知', '纯展示位 · 不跳转'),
]

if __name__ == '__main__':
    os.makedirs(OUT_COVER, exist_ok=True)
    os.makedirs(OUT_BANNER, exist_ok=True)
    for name, ac, kick, t, s in COVERS:
        img = build_cover(ac, kick, t, s)
        p = os.path.join(OUT_COVER, name + '.png')
        img.save(p)
        print('cover ', name, img.size)
    for name, ac, kick, t, s in BANNERS:
        img = build_banner(ac, kick, t, s)
        p = os.path.join(OUT_BANNER, name + '.png')
        img.save(p)
        print('banner', name, img.size)
    print('DONE')
