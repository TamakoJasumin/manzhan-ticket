# Lucide 图形源（vendor）

小程序 23 个线性图标的 SVG 源。**只放实际用到的图标**，不带整包（lucide-static 有 1600+ 个）。

- 来源：[lucide-static](https://unpkg.com/lucide-static/) `1.59.0`
- 许可证：ISC，见同目录 `LICENSE`；每个 SVG 内也保留了 `@license lucide-static v1.59.0 - ISC` 注释
- 为什么 vendor 进仓库：`gen_icons.py` 读本地文件，**不联网、不随上游漂移**，
  换源结果可复现（98 张 PNG md5 可逐字节校验）

## 文件名 = Lucide 名，不是业务 key

业务 key 到 Lucide 名的映射在 `scripts/gen_icons.py` 的 `LUCIDE` 字典里。
例如 `volunteer → handshake`、`transferred → forward`、`blackCard → crown`。

**要换某个图标的图形**：改 `LUCIDE` 映射（并补下对应 SVG），不要改这里已有文件的内容。

## 加一个新图标

```bash
cd manzhan-ticket
# 1) 下载（版本号必须与 VERSION 一致）
curl -fsSL -o scripts/vendor/lucide/<lucide-name>.svg \
  https://unpkg.com/lucide-static@1.59.0/icons/<lucide-name>.svg
# 2) 在 gen_icons.py 的 LUCIDE 里加 key → <lucide-name>
# 3) 在 BODIES_OWN 里加同名 key（回退源，值可先写个占位 path）
#    两边 key 集不一致时脚本会直接 SystemExit，不会漏
# 4) 重跑
python scripts/gen_icons.py
```

## 升级 Lucide 版本

```bash
V=新版本号
for n in $(ls scripts/vendor/lucide/*.svg | xargs -n1 basename | sed 's/.svg$//'); do
  curl -fsSL -o "scripts/vendor/lucide/$n.svg" "https://unpkg.com/lucide-static@$V/icons/$n.svg"
done
curl -fsSL -o scripts/vendor/lucide/LICENSE "https://unpkg.com/lucide-static@$V/LICENSE"
echo $V > scripts/vendor/lucide/VERSION
# 同步改 gen_icons.py 的 VENDOR_VERSION，再重跑并肉眼过一遍 contact sheet
```

⚠️ 上游可能给图标改名或改 path。升级后必须重新看 20px 档是否还能认出语义。

## 硬约束（改图前必读）

- 必须是 **24×24 viewBox + 纯描边（fill=none）**，否则 `lucide_body()` 会拒绝构建
- 线宽不必管：节点级 `stroke-width` 会在抽取时被丢弃，最终统一为 2
- 不要放 Tabler 那种 `fill="none"` 的 24×24 透明底占位 path（抽取器会跳过它，但没必要留）
