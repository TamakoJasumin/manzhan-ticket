import java.awt.font.FontRenderContext;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * CaptchaService 渲染效果验证（一次性脚本，不进源码树）。
 *
 * 目的：确认 4 位 + 220×88 + 固定字号 40 下字符不重叠、不越界。
 * 运行：javac CaptchaRenderCheck.java && java CaptchaRenderCheck
 */
public class CaptchaRenderCheck {
    private static final char[] ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();
    private static final int CODE_LENGTH = 4;
    private static final int WIDTH = 220;
    private static final int HEIGHT = 88;
    private static final int LINE_COUNT = 2;
    private static final int FONT_SIZE = 40;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static void main(String[] args) throws Exception {
        // 逐字符测量实际宽度，判断是否超过 charWidth（220/5≈44px）
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, FONT_SIZE);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D pg = probe.createGraphics();
        pg.setFont(font);
        int charWidth = WIDTH / (CODE_LENGTH + 1);
        int maxGlyph = 0, minGlyph = Integer.MAX_VALUE;
        for (char c : ALPHABET) {
            int w = pg.getFontMetrics().stringWidth(String.valueOf(c));
            maxGlyph = Math.max(maxGlyph, w);
            minGlyph = Math.min(minGlyph, w);
        }
        pg.dispose();
        System.out.println("charWidth(槽宽) = " + charWidth + "px");
        System.out.println("字符宽度范围   = " + minGlyph + " ~ " + maxGlyph + "px");
        System.out.println("最宽字符是否超出槽宽: " + (maxGlyph > charWidth ? "❌ 会重叠" : "✅ 不重叠"));

        // 纵向：44px 字号在 88px 高内，基线 y = HEIGHT/2 + FONT/3 ≈ 58
        int y = HEIGHT / 2 + FONT_SIZE / 3;
        int ascent = (int) font.getLineMetrics("A", new FontRenderContext(null, true, true)).getAscent();
        int descent = (int) font.getLineMetrics("A", new FontRenderContext(null, true, true)).getDescent();
        System.out.println("基线 y = " + y + "，ascent=" + ascent + " descent=" + descent);
        System.out.println("顶部越界(y-ascent<0): " + ((y - ascent < 0) ? "❌ 越界" : "✅ 正常"));
        System.out.println("底部越界(y+descent>HEIGHT): " + ((y + descent > HEIGHT) ? "❌ 越界" : "✅ 正常"));

        // 实渲一张保存，供人工目检
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(245, 247, 250));
        g.fillRect(0, 0, WIDTH, HEIGHT);
        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < LINE_COUNT; i++) {
            int r = 215 + RANDOM.nextInt(20);
            g.setColor(new Color(r, r, r));
            g.drawLine(RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT),
                    RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT));
        }
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        g.setFont(font);
        for (int i = 0; i < CODE_LENGTH; i++) {
            g.setColor(new Color(20 + RANDOM.nextInt(90), 20 + RANDOM.nextInt(90), 20 + RANDOM.nextInt(90)));
            g.drawString(String.valueOf(code.charAt(i)), charWidth / 2 + i * charWidth, y);
        }
        g.dispose();
        File out = new File("captcha-sample.png");
        ImageIO.write(image, "png", out);
        System.out.println("样例码 = " + code + "（已保存 " + out.getAbsolutePath() + "）");
    }
}
