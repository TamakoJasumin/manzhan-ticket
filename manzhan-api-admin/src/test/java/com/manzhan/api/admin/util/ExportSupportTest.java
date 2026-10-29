package com.manzhan.api.admin.util;

import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.service.ExportTaskService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 导出公共件的行为锁定（纯单元测试，不启 Spring 上下文、不连库）。
 *
 * <h3>为什么这些断言必须存在</h3>
 *
 * <p>{@code paramsJson} 的返回值是 5 分钟幂等键的一部分 ——
 * {@code ExportTaskService} 用 {@code eq("params", paramsJson)} 做**字符串全等**匹配。
 * 收口前它是四个 Controller 各自手拼的，这里把四处**改前的真实输出**逐字锁定，
 * 保证换成 Jackson 后字节不变；一旦有人调整键序或加了空格，这几个用例会立刻红。
 */
class ExportSupportTest {

    private static final AdminPrincipal PRINCIPAL =
            new AdminPrincipal(1L, "admin", true, List.of("SUPER_ADMIN"), List.of("*"), "sid");

    // ==================== paramsJson：与改前手拼实现字节一致 ====================

    @Test
    @DisplayName("用户导出：全空筛选的输出与改前一致")
    void userParamsAllNull() {
        assertThat(ExportSupport.paramsJson("keyword", null, "status", null))
                .isEqualTo("{\"keyword\":null,\"status\":null}");
    }

    @Test
    @DisplayName("订单导出：数字不加引号、null 输出 null、键序与改前一致")
    void orderParamsKeepsNumberAndOrder() {
        String actual = ExportSupport.paramsJson(
                "orderNo", "ORD20261028001",
                "userId", 123L,
                "eventId", null,
                "status", "PAID",
                "payType", null,
                "startTime", "2026-10-01 00:00:00",
                "endTime", null,
                "minAmount", 100L,
                "maxAmount", null);

        assertThat(actual).isEqualTo("{\"orderNo\":\"ORD20261028001\",\"userId\":123,\"eventId\":null,"
                + "\"status\":\"PAID\",\"payType\":null,\"startTime\":\"2026-10-01 00:00:00\","
                + "\"endTime\":null,\"minAmount\":100,\"maxAmount\":null}");
    }

    @Test
    @DisplayName("报名导出：纯数字字段与业务键序")
    void signupParams() {
        assertThat(ExportSupport.paramsJson(
                "itemId", 9L, "eventId", 3L, "status", "APPROVED",
                "startTime", null, "endTime", null))
                .isEqualTo("{\"itemId\":9,\"eventId\":3,\"status\":\"APPROVED\","
                        + "\"startTime\":null,\"endTime\":null}");
    }

    @Test
    @DisplayName("兑换码导出：两个字符串字段")
    void redeemCodeParams() {
        assertThat(ExportSupport.paramsJson("batchNo", "B20261028", "status", null))
                .isEqualTo("{\"batchNo\":\"B20261028\",\"status\":null}");
    }

    @Test
    @DisplayName("转义：引号/反斜杠/换行/制表符与手写实现一致，中文不转义")
    void escaping() {
        String actual = ExportSupport.paramsJson("k", "a\"b\\c\nd\te", "cn", "漫展");
        assertThat(actual).isEqualTo("{\"k\":\"a\\\"b\\\\c\\nd\\te\",\"cn\":\"漫展\"}");
    }

    @Test
    @DisplayName("控制字符：手写实现会写出非法 JSON，Jackson 正确转成 \\u00XX（本次修复点）")
    void controlCharIsProperlyEscaped() {
        String actual = ExportSupport.paramsJson("k", "a\u0001b");
        assertThat(actual).isEqualTo("{\"k\":\"a\\u0001b\"}");
    }

    @Test
    @DisplayName("成对入参校验：奇数个参数直接拒绝，不做静默截断")
    void oddArgsRejected() {
        assertThatThrownBy(() -> ExportSupport.paramsJson("k"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ==================== createTask：契约码映射 ====================

    @Test
    @DisplayName("并发超限：通道的 40002 纠正为契约码 40040 + HTTP 429")
    void concurrentLimitMapped() {
        ExportTaskService service = mock(ExportTaskService.class);
        when(service.createTask(anyLong(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new BizException(40002, "同一账号已有导出任务在执行"));

        assertThatThrownBy(() -> ExportSupport.createTask(service, PRINCIPAL, "USER",
                "{\"keyword\":null}", "f.csv", params -> List.of(List.of("a"))))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    BizException biz = (BizException) e;
                    assertThat(biz.getCode()).isEqualTo(40040);
                    assertThat(biz.getHttpStatus()).isEqualTo(429);
                });
    }

    @Test
    @DisplayName("其它业务异常原样透传，不被改写")
    void otherExceptionPassThrough() {
        ExportTaskService service = mock(ExportTaskService.class);
        when(service.createTask(anyLong(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new BizException(40102, "别的错误"));

        assertThatThrownBy(() -> ExportSupport.createTask(service, PRINCIPAL, "USER",
                "{}", "f.csv", params -> List.of()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(40102));
    }

    @Test
    @DisplayName("正常路径：操作人身份与参数快照原样传给通道")
    void createTaskPassesThrough() {
        ExportTaskService service = mock(ExportTaskService.class);
        ExportTask task = new ExportTask();
        when(service.createTask(anyLong(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(task);

        ExportTask result = ExportSupport.createTask(service, PRINCIPAL, "ORDER",
                "{\"orderNo\":null}", "orders.csv", params -> List.of());

        assertThat(result).isSameAs(task);
        verify(service).createTask(eq(1L), eq("admin"), eq("ORDER"),
                eq("{\"orderNo\":null}"), eq("orders.csv"), any());
    }
}
