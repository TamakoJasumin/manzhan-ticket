package com.manzhan.api.admin.util;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

/**
 * 实体通行证二维码渲染（管理端专用，2026-10-20）。
 *
 * <p><b>为什么在服务端出图</b>（而不是前端用 JS 库画）：
 * <ol>
 *   <li>二维码内容是 {@code pass.qr_token}（签名串）。它等价于一张可核验的凭证，
 *       交给前端 JS 处理意味着它会出现在浏览器内存 / devtools 里，而这张图本来
 *       只需要被「打印」—— 服务端出图，前端拿到的是 PNG 字节，token 不外溢；</li>
 *   <li>管理端没有二维码生成依赖（只有 jsqr 解码库），引一个前端库要动 lockfile，
 *       在内网/离线环境反而更麻烦；</li>
 *   <li>打印清晰度可控：服务端按物理尺寸反推像素，无需前端适配 DPR。</li>
 * </ol>
 *
 * <p><b>与小程序的一致性</b>：小程序 {@code utils/qrcode.js} 用的是「2 模块静默区、
 * ECC M」，本类同样取 {@code MARGIN = 1}（= 1 模块，四边各 1）与
 * {@link ErrorCorrectionLevel#M}，保证同一 token 在两端的码图容错等级相同 ——
 * 否则会出现「手机能扫、打印机扫不出」这种只在现场暴露的差异。
 *
 * <p>不抛 {@code checked} 异常给调用方：二维码生成失败属于「这张卡打不出来」，
 * 由调用方转成 500 / 业务错误处理，而不是让每个 service 方法都声明 throws。
 */
public final class PassCardQrRenderer {

    /** 二维码静默区（模块数）。1 = 四边各留 1 模块，与小程序 canvas 实现一致 */
    private static final int QUIET_ZONE_MODULES = 1;

    /** 黑白阈值：BitMatrix 是布尔矩阵，直接映射，无需灰度计算 */
    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;

    private PassCardQrRenderer() {
    }

    /**
     * 渲染二维码并返回 PNG 的 Base64 串（不含 {@code data:} 前缀）。
     *
     * <p>返回 Base64 而不是二进制流：管理端 axios 带 Bearer token，而
     * {@code <img src>} 无法附加请求头，走独立图片 URL 会 401；内联 data URI 最省事。
     *
     * @param content 二维码内容（通行证场景 = {@code pass.qr_token} 原文）
     * @param pixelSize 目标像素边长（打印建议 ≥ 400，300dpi 下约 34mm）
     * @return PNG 的 Base64 串
     */
    public static String renderBase64Png(String content, int pixelSize) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("二维码内容不能为空");
        }
        if (pixelSize < 100 || pixelSize > 2000) {
            throw new IllegalArgumentException("二维码尺寸需在 100~2000 像素之间：" + pixelSize);
        }
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, QUIET_ZONE_MODULES);
        try {
            BitMatrix matrix = new QRCodeWriter()
                    .encode(content, BarcodeFormat.QR_CODE, pixelSize, pixelSize, hints);
            int width = matrix.getWidth();
            int height = matrix.getHeight();
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    image.setRGB(x, y, matrix.get(x, y) ? BLACK : WHITE);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (WriterException | IOException e) {
            // 内容超长 / 编码器异常：统一包装成运行时异常，由 Controller 转 500
            throw new IllegalStateException("通行证二维码生成失败", e);
        }
    }
}
