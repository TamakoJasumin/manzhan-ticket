package com.manzhan.api.admin.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.service.ExportTaskService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 导出链路的公共件（2026-10-28 收口）。
 *
 * <h3>为什么要有这个类</h3>
 *
 * <p>用户 / 订单 / 报名 / 兑换码四个导出端点此前各抄了一份
 * {@code quote()}（手写 JSON 转义）和 {@code createExportTask()}（40002→40040 码值映射），
 * 四份 {@code quote()} 逐字相同（md5 一致）。这份重复的实际风险不在行数：
 * <ul>
 *   <li>手写转义只处理 {@code " \ \n \r \t}，其余控制字符会写出**非法 JSON**；
 *       而幂等键靠 {@code ExportTaskService} 的 {@code eq("params", paramsJson)} 做**字符串全等**匹配，
 *       一条被写坏的快照会让「5 分钟内重复提交」静默失效；</li>
 *   <li>契约码 40040 的映射改一次要动四处，漏一处就是「同样的操作返回不同错误码」。
 *       <b>兑换码导出原本就没有这层映射</b>（并发超限时返回 40002 / HTTP 400），本次一并补齐。</li>
 * </ul>
 *
 * <h3>为什么用 Jackson 而不是继续拼字符串</h3>
 *
 * <p>键序由 {@link LinkedHashMap} 保证，Jackson 默认不输出空格，数字不加引号、null 输出 {@code null} ——
 * 四个导出端点的输出与历史手写实现**字节一致**，幂等键不受影响；四处改前的真实快照已在
 * {@code ExportSupportTest} 里逐字锁定，防止后人调整键序或加空格。
 *
 * <p>时间入参的解析与格式见 {@link ParamTime}（同一批收口，但那是「契约 §5.0 入参」的公共约定，
 * 不止导出在用）。
 */
public final class ExportSupport {

    /** 并发导出超限（契约 §3.1 {@code 40040}，HTTP 429）。 */
    public static final int CODE_CONCURRENT_LIMIT = 40040;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ExportSupport() {
    }

    /**
     * 导出筛选参数快照（同时是 5 分钟幂等键的一部分）。
     *
     * <p>入参是「键, 值, 键, 值…」的成对序列，**顺序即输出顺序**：调用方务必保持与历史实现相同的键序，
     * 否则幂等键变化会让同一请求在 5 分钟内重复建任务。
     *
     * @param keyValuePairs 键值对；值允许为 {@code null}（输出 JSON {@code null}）
     */
    public static String paramsJson(Object... keyValuePairs) {
        if (keyValuePairs.length % 2 != 0) {
            throw new IllegalArgumentException("导出参数快照必须成对传入：键, 值, 键, 值…");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        for (int i = 0; i < keyValuePairs.length; i += 2) {
            params.put((String) keyValuePairs[i], keyValuePairs[i + 1]);
        }
        try {
            return MAPPER.writeValueAsString(params);
        } catch (JsonProcessingException e) {
            // 只序列化 String / Long 等简单值，理论上不可达；真到了这里说明传了不可序列化对象
            throw new IllegalStateException("导出参数快照序列化失败", e);
        }
    }

    /**
     * 创建导出任务，并把通道的并发限流错误码纠正为契约码。
     *
     * <p>{@code ExportTaskService#createTask} 对「同账号并发导出 &gt; 1」抛 {@code 40002}；
     * 契约 §3.1 规定该场景应返回 {@code 40040}（HTTP 429），故在调用侧做一次码值映射。
     *
     * <p>{@code paramsJson} 会原样作为后台线程 {@code rowsProvider} 的入参，保持「任务里存什么、
     * 生成时就拿到什么」的一致性。
     */
    public static ExportTask createTask(ExportTaskService service, AdminPrincipal principal,
                                       String exportType, String paramsJson, String fileName,
                                       Function<String, List<List<String>>> rowsProvider) {
        try {
            return service.createTask(principal.adminId(), principal.username(), exportType,
                    paramsJson, fileName, rowsProvider);
        } catch (BizException e) {
            if (e.getCode() == 40002) {
                throw new BizException(CODE_CONCURRENT_LIMIT, 429, e.getMessage());
            }
            throw e;
        }
    }
}
