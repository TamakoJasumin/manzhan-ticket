#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""把小程序三屏（首页 / 活动详情 / 选券）的**真实 WXSS** 拼成一页 HTML，用于设计对齐验收。

为什么要有这个脚本：
- 小程序没法直接截图给评审看，而「照稿对齐」最容易翻车的不是结构、是**数值**
  （间距、字阶、硬投影偏移）。手抄一遍 HTML 复刻只会验证手抄的那份；
- 所以这里**直接读 wxss 源文件**，只做 `rpx → px`（375 宽下 1rpx = 0.5px）与
  `page{} → :root{}` 的机械转换，样式一处都不重写。WXML 结构由下面的 MARKUP 手工镜像，
  改版时两边一起改（脚本顶部有「与 WXML 同步」的提醒）。

用法：
    python scripts/preview_aligned_screens.py            # 出 HTML + 截图
    python scripts/preview_aligned_screens.py --no-shot  # 只出 HTML
"""

import io
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MINIAPP = os.path.join(os.path.dirname(ROOT), 'manzhan-miniapp')
OUT_HTML = os.path.join(ROOT, 'docs', 'ALIGN-PREVIEW.html')
SHOT_DIR = os.path.join(ROOT, 'scripts', 'images', '_build')
CHROME = r'C:\Users\Admin\AppData\Local\ms-playwright\chromium-1208\chrome-win64\chrome.exe'


def rpx_to_px(css):
    """rpx → px（375 宽：1rpx = 0.5px）。只处理数值，不碰选择器与注释。"""
    def half(m):
        val = float(m.group(1)) / 2.0
        text = ('%g' % val)
        return text + 'px'
    return re.sub(r'(-?\d+(?:\.\d+)?)rpx', half, css)


def strip_comments(css):
    return re.sub(r'/\*.*?\*/', '', css, flags=re.S)


def read(path):
    with io.open(path, encoding='utf-8') as fh:
        return fh.read()


def page_tokens():
    """取 app.wxss 的 page{} 段（唯一 token 源），改成 :root{} 以便 HTML 继承。"""
    css = strip_comments(read(os.path.join(MINIAPP, 'app.wxss')))
    start = css.index('page {')
    depth = 0
    for i in range(start, len(css)):
        if css[i] == '{':
            depth += 1
        elif css[i] == '}':
            depth -= 1
            if depth == 0:
                block = css[start:i + 1]
                break
    block = block.replace('page {', ':root {', 1)
    return rpx_to_px(block)


def css_of(*rel_paths):
    out = []
    for rel in rel_paths:
        css = strip_comments(read(os.path.join(MINIAPP, rel)))
        css = css.replace(':host', '.host')
        out.append(rpx_to_px(css))
    return '\n'.join(out)


MARKUP = u'''
<div class="wrap">

  <div class="head">
    <div class="kick">Align Review · 2026-10-20 · v2</div>
    <h1>首页 / 活动详情 / 确认订单 / 选券　<em>按预览稿 v2 重排</em></h1>
    <p class="lede">
      四屏样式**全部来自小程序 wxss 源文件**（脚本按 1rpx = 0.5px 机械换算），不是重画稿。
      改样式后重跑 <code>python scripts/preview_aligned_screens.py</code> 即可复核。
    </p>
    <div class="meta">
      <div><b>屏 1</b>去掉 Banner 与入口条，只剩 搜索 → 推荐 → 在售</div>
      <div><b>屏 2</b>图头改墨底海报（墨罩 + 网格 + 海报大字 + 酸黄竖条）</div>
      <div><b>屏 3</b>确认订单改「单据卡 + 须知 + 分组行」</div>
      <div><b>屏 4</b>选券层底部给「已减」</div>
    </div>
  </div>

  <div class="row">

    <!-- ================= 屏 1 · 首页 ================= -->
    <div class="col col-1">
      <div class="col-head"><b>01</b> 首页 · 购票 tab<span>没有运营位，也没有入口条</span></div>
      <div class="phone"><div class="screen">

        <div class="index">
          <div class="hd-search">
            <span class="hd-search-ic">&#9906;</span>
            <span class="hd-search-ph">搜漫展名称</span>
          </div>

          <div class="hd-sec">
            <span class="hd-sec-t">为你推荐</span>
            <span class="hd-sec-n mz-num">12</span>
          </div>

          <div class="hd-rail"><div class="hd-rail-track">
            <div class="hd-rail-card">
              <div class="hd-poster"><div class="hd-poster-img" style="{{cover('spring')}}"></div><div class="hd-poster-bar"></div></div>
              <span class="hd-rail-title">春日漫游 · 同人展 2026 成都站</span>
              <span class="hd-rail-date mz-num">04.18 — 04.20</span>
            </div>
            <div class="hd-rail-card">
              <div class="hd-poster"><div class="hd-poster-img" style="{{cover('winter')}}"></div><div class="hd-poster-bar"></div></div>
              <span class="hd-rail-title">霓虹回声 · Cos 专场</span>
              <span class="hd-rail-date mz-num">05.02 — 05.03</span>
            </div>
            <div class="hd-rail-card">
              <div class="hd-poster"><div class="hd-poster-img" style="{{cover('summer')}}"></div><div class="hd-poster-bar"></div></div>
              <span class="hd-rail-title">纸上集会 · 独立插画</span>
              <span class="hd-rail-date mz-num">05.24</span>
            </div>
          </div></div>

          <div class="hd-sec"><span class="hd-sec-t">在售活动</span><span class="hd-sec-n mz-num">12</span></div>

          <div class="hd-list">
            <div class="hd-item">
              <div class="hd-thumb" style="{{cover('spring')}}"></div>
              <div class="hd-main">
                <span class="hd-title">春日漫游 · 同人展 2026 成都站</span>
                <div class="hd-tags"><span class="mz-tag mz-tag--line">3 种票</span></div>
                <span class="hd-meta mz-num">04.18 — 04.20 · 世纪城 2 号馆</span>
                <div class="hd-foot">
                  <span class="host price size-md tone-ink"><span class="symbol">¥</span><span class="main mz-num">128.00</span><span class="from">起</span></span>
                  <span class="hd-stock">查看详情 ›</span>
                </div>
              </div>
            </div>
            <div class="hd-item">
              <div class="hd-thumb" style="{{cover('winter')}}"></div>
              <div class="hd-main">
                <span class="hd-title">霓虹回声 · Cos 专场</span>
                <div class="hd-tags"><span class="mz-tag mz-tag--line">2 种票</span></div>
                <span class="hd-meta mz-num">05.02 — 05.03 · 东郊记忆</span>
                <div class="hd-foot">
                  <span class="host price size-md tone-ink"><span class="symbol">¥</span><span class="main mz-num">88.00</span><span class="from">起</span></span>
                  <span class="hd-stock">查看详情 ›</span>
                </div>
              </div>
            </div>
            <div class="hd-item">
              <div class="hd-thumb" style="{{cover('summer')}}"></div>
              <div class="hd-main">
                <span class="hd-title">纸上集会 · 独立插画</span>
                <div class="hd-tags"><span class="mz-tag mz-tag--line">1 种票</span></div>
                <span class="hd-meta mz-num">05.24 · 东郊记忆</span>
                <div class="hd-foot">
                  <span class="host price size-md tone-ink"><span class="symbol">¥</span><span class="main mz-num">58.00</span><span class="from">起</span></span>
                  <span class="hd-stock">查看详情 ›</span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <div class="tabbar"><span class="on">购票</span><span>报名</span><span>我的</span></div>
      </div></div>
    </div>

    <!-- ================= 屏 2 · 活动详情 ================= -->
    <div class="col col-2">
      <div class="col-head"><b>02</b> 活动详情<span>图头 = 16:9 横图相册（可多图）</span></div>
      <div class="phone"><div class="screen">

        <div class="detail">
          <!-- 图头：16:9 横图相册，不压字、不加遮罩（多图才有指示器） -->
          <div class="d-hero">
            <div class="d-hero-img" style="{{cover('detail1')}}"></div>
            <div class="d-hero-dots">
              <span class="d-hero-dot is-on"></span>
              <span class="d-hero-dot"></span>
            </div>
            <span class="d-hero-count mz-num">1 / 2</span>
          </div>

          <div class="d-panel">
            <span class="d-title">春日漫游 · 同人展 2026 成都站</span>
            <span class="d-sub">第 7 届 · 同人志 / 插画 / 舞台</span>
            <div class="d-rows">
              <div class="d-row"><span class="d-k">时间</span><span class="d-v">2026-04-18 09:00 — 2026-04-20 18:00</span></div>
              <div class="d-row"><span class="d-k">场馆</span><div class="d-vbox"><span class="d-v">世纪城新国际会展中心 2 号馆</span><span class="d-v-sub">成都市武侯区世纪城路 198 号</span></div></div>
              <div class="d-row"><span class="d-k">城市</span><span class="d-v">成都</span></div>
            </div>

            <div class="d-promise">
              <div class="d-promise-icon"><span class="d-promise-icon-text">i</span></div>
              <div class="d-promise-body">
                <span class="d-promise-line"><b class="d-promise-strong">实名制 · 一票一证</b>，入场人证票三者一致</span>
                <span class="d-promise-line">电子票二维码入场，当场核销</span>
                <span class="d-promise-line">退款需人工审核，非即时到账</span>
              </div>
            </div>
          </div>

          <div class="d-sec">
            <div class="d-sec-head"><span class="d-sec-title">选择场次</span><span class="d-sec-hint">必选</span></div>
            <div class="d-chips">
              <div class="d-chip is-on"><span class="d-chip-text">4/18 周六</span></div>
              <div class="d-chip"><span class="d-chip-text">4/19 周日</span></div>
              <div class="d-chip is-off"><span class="d-chip-text">4/20 周一</span><span class="mz-tag mz-tag--mute d-chip-tag">已售罄</span></div>
            </div>
          </div>

          <div class="d-sec">
            <div class="d-sec-head"><span class="d-sec-title">选择票种</span><span class="d-sec-hint">售至 04.17</span></div>
            <div class="d-tickets">
              <div class="d-ticket is-on">
                <div class="d-ticket-main">
                  <div class="d-ticket-row"><span class="d-ticket-name">单日票 · 4/18</span><span class="mz-tag mz-tag--line d-ticket-tag">普通</span></div>
                  <span class="d-ticket-stock">余 8 张 · 每人限购 4 张</span>
                </div>
                <span class="host price size-md tone-primary"><span class="symbol">¥</span><span class="main mz-num">128.00</span></span>
              </div>
              <div class="d-ticket is-off">
                <div class="d-ticket-main">
                  <div class="d-ticket-row"><span class="d-ticket-name">三日通票</span><span class="mz-tag mz-tag--mute d-ticket-tag">已售罄</span></div>
                  <span class="d-ticket-stock">04.10 开售下一批</span>
                </div>
                <span class="host price size-md tone-primary"><span class="symbol">¥</span><span class="main mz-num main-strike">298.00</span></span>
              </div>
            </div>
          </div>

          <div class="d-qty">
            <span class="d-qty-label">购买数量</span>
            <div class="d-stepper">
              <div class="d-step is-off"><span class="d-step-text">−</span></div>
              <span class="d-step-value mz-num">1</span>
              <div class="d-step"><span class="d-step-text">+</span></div>
            </div>
          </div>

          <div class="d-sec">
            <div class="d-sec-head"><span class="d-sec-title">入场人</span><span class="d-sec-hint">需 1 位</span></div>
            <div class="d-realname-summary">
              <div class="d-realname-check"><span class="d-realname-check-text">✓</span></div>
              <div class="d-realname-info">
                <span class="d-realname-count">已添加 2 位实名</span>
                <span class="d-realname-sub">下单时从你的实名中选择 1 位入场人</span>
              </div>
              <span class="d-realname-link">管理 ›</span>
            </div>
            <span class="d-hint">每张票需绑定 1 位入场人，入场时人证票三者一致</span>
          </div>
        </div>

        <div class="d-foot">
          <div class="d-foot-sum">
            <span class="d-foot-label">合计</span>
            <span class="host price size-lg tone-ink"><span class="symbol">¥</span><span class="main mz-num">128.00</span></span>
            <span class="d-foot-count">1 张</span>
            <span class="d-foot-coupon"><span class="d-foot-coupon-text">优惠券 ›</span></span>
          </div>
          <div class="d-foot-btns">
            <div class="d-foot-cart"><span class="d-foot-cart-text">购物车</span><span class="d-foot-cart-badge">2</span></div>
            <div class="d-btn d-btn-sec"><span class="d-btn-sec-text">加入购物车</span></div>
            <div class="d-btn d-btn-pri"><span class="d-btn-pri-text">立即购买</span></div>
          </div>
        </div>
      </div></div>
    </div>

    <!-- ================= 屏 3 · 确认订单半屏 ================= -->
    <div class="col col-3">
      <div class="col-head"><b>03</b> 确认订单<span>单据卡 + 须知 + 分组行</span></div>
      <div class="phone"><div class="screen">

        <div class="behind">
          <div class="behind-hero"></div>
          <div class="behind-title">春日漫游 · 同人展 2026 成都站</div>
          <div class="behind-sub">第 7 届 · 同人志 / 插画 / 舞台</div>
          <div class="behind-row"><span>时间</span><b>2026-04-18 09:00 — 04-20 18:00</b></div>
          <div class="behind-row"><span>场馆</span><b>世纪城新国际会展中心 2 号馆</b></div>
          <div class="behind-ticket">单日票 · 4/18 周六</div>
        </div>

        <div class="st-mask">
          <div class="st-sheet">
            <div class="st-head">
              <span class="st-title">确认订单</span>
              <div class="st-close"><span class="st-close-text">✕</span></div>
            </div>

            <div class="st-body">
              <div class="st-order">
                <div class="st-order-thumb" style="{{cover('spring')}}"></div>
                <div class="st-order-main">
                  <span class="st-order-title">春日漫游 · 同人展 2026 成都站</span>
                  <span class="st-order-sub">单日票 · 4/18 周六　共 1 张</span>
                  <div class="st-order-price">
                    <span class="st-order-price-label">原价</span>
                    <span class="host price size-sm tone-ink"><span class="symbol">¥</span><span class="main mz-num">128.00</span></span>
                  </div>
                </div>
              </div>

              <div class="st-notice">
                <div class="st-notice-icon"><span class="st-notice-icon-text">!</span></div>
                <span class="st-notice-text">退款需人工审核（两级），非即时到账</span>
                <span class="st-notice-link">须知 ›</span>
              </div>

              <div class="st-grp"><span class="st-grp-name">优惠券</span></div>
              <div class="st-row st-row-link">
                <span class="st-row-label">已选 · 新用户立减</span>
                <div class="st-row-value">
                  <span class="st-coupon-minus">−</span>
                  <span class="host price size-sm tone-primary"><span class="symbol">¥</span><span class="main mz-num">40.00</span></span>
                </div>
                <span class="st-arrow">›</span>
              </div>

              <div class="st-grp">
                <span class="st-grp-name">入场人</span>
                <span class="st-grp-hint">已选 1/1</span>
              </div>
              <div class="st-row st-row-on">
                <div class="st-check st-check-on"></div>
                <span class="st-row-name">张*明</span>
                <span class="st-row-tag">身份证</span>
              </div>
              <div class="st-row">
                <div class="st-check"></div>
                <span class="st-row-name">李*华</span>
                <span class="st-row-tag">身份证</span>
              </div>
            </div>

            <div class="st-foot">
              <div class="st-foot-left">
                <span class="st-foot-label">已减</span>
                <span class="host price size-lg tone-primary"><span class="symbol">¥</span><span class="main mz-num">40.00</span></span>
              </div>
              <div class="st-btn"><span class="st-btn-text">提交订单</span></div>
            </div>
          </div>
        </div>
      </div></div>
    </div>

    <!-- ================= 屏 4 · 选券 ================= -->
    <div class="col col-4">
      <div class="col-head"><b>04</b> 选券层<span>单选 + 虚线分组 + 已减</span></div>
      <div class="phone"><div class="screen cs-stage">

        <div class="cs-mask">
          <div class="cs-sheet">
            <div class="cs-head">
              <span class="cs-title">选择优惠券</span>
              <div class="cs-close"><span class="cs-close-text">✕</span></div>
            </div>
            <div class="cs-body">
              <div class="cs-row">
                <div class="cs-radio"></div>
                <div class="cs-main"><span class="cs-name">不使用优惠券</span></div>
              </div>
              <div class="cs-row cs-row-on">
                <div class="cs-radio cs-radio-on"></div>
                <div class="cs-main">
                  <span class="cs-name">新用户立减</span>
                  <div class="cs-desc"><span class="cs-desc-text">满 100 可用 · 05.31 前有效</span></div>
                </div>
                <div class="cs-value"><span class="cs-value-minus">−</span><span class="host price size-md tone-primary"><span class="symbol">¥</span><span class="main mz-num">40.00</span></span></div>
              </div>
              <div class="cs-group"><span class="cs-group-name">可用券</span><span class="cs-group-count">2 张</span></div>
              <div class="cs-row">
                <div class="cs-radio"></div>
                <div class="cs-main">
                  <span class="cs-name">早鸟补贴</span>
                  <div class="cs-desc"><span class="cs-desc-text">满 200 可用 · 本单差 ¥72</span></div>
                </div>
                <div class="cs-value"><span class="cs-value-minus">−</span><span class="host price size-md tone-primary"><span class="symbol">¥</span><span class="main mz-num">30.00</span></span></div>
              </div>
              <div class="cs-group cs-group-gap"><span class="cs-group-name">不可用</span><span class="cs-group-count">1 张</span></div>
              <div class="cs-row cs-row-off">
                <div class="cs-radio cs-radio-off"></div>
                <div class="cs-main">
                  <span class="cs-name cs-name-off">Cos 专场券</span>
                  <span class="cs-desc-text cs-desc-off">仅限「霓虹回声」活动</span>
                </div>
                <div class="cs-value"><span class="cs-value-minus cs-value-off">−</span><span class="host price size-md tone-mute"><span class="symbol">¥</span><span class="main mz-num">50.00</span></span></div>
              </div>
            </div>
            <div class="cs-foot">
              <div class="cs-foot-left">
                <span class="cs-foot-label">已减</span>
                <span class="host price size-lg tone-primary"><span class="symbol">¥</span><span class="main mz-num">40.00</span></span>
              </div>
              <div class="cs-btn"><span class="cs-btn-text">确定</span></div>
            </div>
          </div>
        </div>
      </div></div>
    </div>

  </div>
</div>
'''


PAGE_CSS = u'''
/* 评审页外壳（与小程序无关，只用于摆三台手机） */
*{box-sizing:border-box;margin:0;padding:0}
body{background:#EFEBE4;color:#14110F;padding:42px 28px 60px;
  font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Hiragino Sans GB','Microsoft YaHei',sans-serif;
  -webkit-font-smoothing:antialiased}
.wrap{max-width:1620px;margin:0 auto}
.kick{font-size:11px;font-weight:800;letter-spacing:.16em;text-transform:uppercase;color:#4A443E}
.kick:before{content:'';display:inline-block;width:26px;height:2px;background:#FF4D57;
  margin-right:9px;vertical-align:middle}
h1{font-size:32px;line-height:1.1;letter-spacing:-.035em;font-weight:800;margin:14px 0 12px}
h1 em{font-style:normal;color:#FF4D57}
.lede{font-size:13.5px;line-height:1.75;color:#4A443E;max-width:760px}
.lede code{font-family:ui-monospace,Menlo,Consolas,monospace;font-size:12px;background:#fff;
  padding:1px 5px;border-radius:4px}
.meta{display:flex;gap:18px;flex-wrap:wrap;margin-top:16px;padding-top:14px;
  border-top:1px solid rgba(20,17,15,.16);font-size:11.5px;color:#8A8078}
.meta b{color:#14110F}
.row{display:grid;grid-template-columns:repeat(4,375px);gap:26px;margin-top:26px;align-items:start}
.col-head{display:flex;flex-direction:column;gap:4px;margin-bottom:10px;font-size:13px;font-weight:700}
.col-head b{display:inline-block;font-size:10.5px;letter-spacing:.09em;color:#FF4D57;
  border:1.5px solid #14110F;border-radius:999px;padding:2px 8px;margin-right:6px}
.col-head span{font-size:11px;font-weight:500;color:#8A8078}
.phone{width:375px;height:812px;border-radius:38px;overflow:hidden;background:#FAF7F2;
  box-shadow:0 0 0 8px #1B1815,0 22px 46px -18px rgba(20,17,15,.42)}
.screen{width:375px;height:812px;overflow:hidden;position:relative;background:#FAF7F2}
/* 预览页里的 tabBar 复制品（真机是原生 tabBar，样式拿不到） */
.tabbar{position:absolute;left:0;right:0;bottom:0;height:50px;display:grid;
  grid-template-columns:repeat(3,1fr);border-top:1.5px solid #14110F;background:#FAF7F2;
  font-size:9.5px;font-weight:700;color:#B4ACA2;padding-bottom:8px}
.tabbar span{display:flex;align-items:center;justify-content:center}
.tabbar .on{color:#14110F}
/* 选券屏的背景是「确认订单」页，这里用简化复刻，只为给出遮罩下的层次 */
.cs-stage{background:#FAF7F2}
.fake-order{padding:14px 14px 0}
.fo-card{display:flex;gap:11px;border:1.5px solid #14110F;border-radius:14px;padding:12px;background:#fff}
.fo-thumb{width:56px;height:74px;border-radius:6px;background:#2A2F86;flex:none}
.fo-main{flex:1;min-width:0}
.fo-title{font-size:13px;font-weight:800;letter-spacing:-.03em;line-height:1.35}
.fo-sub{font-size:10.5px;color:#8A8078;font-weight:600;margin-top:4px}
.fo-line{display:flex;justify-content:space-between;align-items:baseline;margin-top:8px;
  font-size:10px;color:#8A8078;font-weight:700}
.fo-line b{font-size:16px;font-weight:800;color:#FF4D57;letter-spacing:-.04em}
.fo-tip{font-size:10.5px;color:#4A443E;font-weight:600;padding:12px 2px}
.fo-group{font-size:10px;font-weight:800;letter-spacing:.1em;color:#8A8078;padding:8px 0 8px}
.fo-row{display:flex;justify-content:space-between;padding:11px 0;border-top:1px solid rgba(20,17,15,.12);
  font-size:12.5px;font-weight:600}
.fo-row b{font-weight:700}
.fo-row .minus{color:#FF4D57}
'''

# 预览页专用补丁：真机上 .cs-mask 是 position:fixed（盖住整屏），
# 在手机框里要改成 absolute，否则会覆盖整页
SHOT_CSS = u'''
/* 单屏模式：?only=1|2|3 只留一屏，方便逐屏截图 */
body.only .row{grid-template-columns:375px;justify-content:center}
body.only .col{display:none}
body.only-1 .col-1,body.only-2 .col-2,body.only-3 .col-3,body.only-4 .col-4{display:block}
body.only .head .lede,body.only .meta,body.only .kick,body.only h1{display:none}
body.only{padding:16px 16px 24px}
body.only .head{min-height:0}
/* 真机上横滑是 scroll-view（自带裁剪），HTML 里要手动裁，否则卡片把页面撑宽 */
.hd-rail{overflow:hidden}
/* 真机上这三个都是 position:fixed（贴视口），手机框里必须改 absolute */
.cs-mask{position:absolute}
.st-mask{position:absolute}
/* 半屏后面那层「详情页残影」：只为让遮罩有东西可压 */
.behind{padding:0 0 16px}
.behind-hero{height:208px;background:#101010}
.behind-title{margin:12px 16px 0;font-size:17px;font-weight:800;letter-spacing:-.03em}
.behind-sub{margin:6px 16px 0;font-size:12px;color:#8A8078;font-weight:600}
.behind-row{display:flex;gap:10px;margin:0 16px;padding:11px 0;border-top:1px solid rgba(20,17,15,.12);
  font-size:12.5px;color:#8A8078;font-weight:600}
.behind-row b{color:#14110F;font-weight:600}
.behind-ticket{margin:12px 16px 0;padding:12px;border:2px solid #14110F;border-radius:14px;
  background:#FBFAEE;font-size:13px;font-weight:800}
.st-sheet{max-height:100%;border-radius:0;border-top:none}
.d-foot{position:absolute}
.screen .detail{padding-bottom:0}
'''


COVER = {
    'spring': '../scripts/images/cover/202610/demo2-spring-sakura.png',
    'winter': '../scripts/images/cover/202610/demo2-winter-starlight.png',
    'summer': '../scripts/images/cover/202610/demo2-summer-fantasy.png',
    # 详情页横图（16:9）：scripts/gen_detail_art.py 产物
    'detail1': '../scripts/images/detail/202610/demo-detail-1.png',
    'detail2': '../scripts/images/detail/202610/demo-detail-2.png',
}


def cover(key):
    """内联背景用的真实封面（演示素材，随仓库走）。"""
    return "background-image:url('%s');background-size:cover;background-position:center" % COVER[key]


def build_html():
    # MARKUP 里的 {{cover('spring')}} 是占位符，这里换成真实内联样式
    markup = re.sub(r"\{\{cover\((['\"])(\w+)\1\)\}\}", lambda m: cover(m.group(2)), MARKUP)
    tokens = page_tokens()
    css = '\n'.join([
        css_of('components/price/index.wxss'),
        css_of('pages/index/index.wxss'),
        css_of('pages/event/detail.wxss'),
        css_of('components/settle-sheet/index.wxss'),
        css_of('components/coupon-sheet/index.wxss'),
    ])
    html = u'''<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<title>对齐验收 · 首页 / 详情 / 选券</title>
<style>
%s
%s
%s
%s
</style>
</head>
<body>
%s
<script>
  (function () {
    var m = /[?&]only=(\d)/.exec(location.search)
    if (m) { document.body.className = 'only only-' + m[1] }
  })()
</script>
</body>
</html>
''' % (tokens, css, PAGE_CSS, SHOT_CSS, MARKUP)
    return html.replace(MARKUP, markup)


def main():
    html = build_html()
    with io.open(OUT_HTML, 'w', encoding='utf-8', newline='\n') as fh:
        fh.write(html)
    print('HTML  ->', OUT_HTML, '(%d bytes)' % os.path.getsize(OUT_HTML))

    if '--no-shot' in sys.argv:
        return
    if not os.path.exists(CHROME):
        print('跳过截图：找不到 chrome', CHROME)
        return
    if not os.path.isdir(SHOT_DIR):
        os.makedirs(SHOT_DIR)
    base = 'file:///' + OUT_HTML.replace('\\', '/')
    shots = [
        ('align-screens.png', base, '1640,1160'),
        ('align-s1-index.png', base + '?only=1', '560,1100'),
        ('align-s2-detail.png', base + '?only=2', '560,1100'),
        ('align-s3-settle.png', base + '?only=3', '560,1100'),
        ('align-s4-coupon.png', base + '?only=4', '560,1100'),
    ]
    for name, url, size in shots:
        shot = os.path.join(SHOT_DIR, name)
        cmd = [
            CHROME, '--headless=new', '--disable-gpu', '--hide-scrollbars',
            '--no-proxy-server', '--force-device-scale-factor=1',
            '--window-size=' + size, '--screenshot=' + shot, url,
        ]
        subprocess.check_call(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        print('SHOT  ->', shot)


if __name__ == '__main__':
    main()
