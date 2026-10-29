package com.manzhan.api.admin.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 契约 §5.0 入参时间解析（纯单元测试）。
 *
 * <h3>为什么这些断言必须存在</h3>
 *
 * <p>收口前同一段逻辑有三种行为：用户端点 trim、订单/报名/兑换码不 trim、
 * 报名项目保存另有一份 {@code parse()} 每次新建格式化器。三个版本对
 * 「前后带空格的时间串」表现不同（一个正常、两个抛 DateTimeParseException），
 * 而前端在部分入口会把用户输入原样传上来。这里把统一后的行为锁死。
 */
class ParamTimeTest {

    @Test
    @DisplayName("null / 空串 / 全空白都视为不传")
    void blankMeansAbsent() {
        assertThat(ParamTime.parseOpt(null)).isNull();
        assertThat(ParamTime.parseOpt("")).isNull();
        assertThat(ParamTime.parseOpt("   ")).isNull();
    }

    @Test
    @DisplayName("标准格式正常解析")
    void standardFormat() {
        assertThat(ParamTime.parseOpt("2026-10-28 10:00:00"))
                .isEqualTo(LocalDateTime.of(2026, 10, 28, 10, 0, 0));
    }

    @Test
    @DisplayName("前后空格被裁剪（收口前只有用户端点这么做，其余会抛异常）")
    void surroundingSpacesTrimmed() {
        assertThat(ParamTime.parseOpt("  2026-10-28 10:00:00  "))
                .isEqualTo(LocalDateTime.of(2026, 10, 28, 10, 0, 0));
    }

    @Test
    @DisplayName("非法格式仍然抛错，不做静默兜底")
    void invalidFormatStillThrows() {
        assertThatThrownBy(() -> ParamTime.parseOpt("2026/10/28"))
                .isInstanceOf(java.time.format.DateTimeParseException.class);
    }
}
