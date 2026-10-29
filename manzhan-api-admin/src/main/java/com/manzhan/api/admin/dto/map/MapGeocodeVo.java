package com.manzhan.api.admin.dto.map;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 逆地理编码响应（ADM-MAP-01）。
 *
 * <p><b>为什么返回里带两个布尔而不是错误码</b>：
 * <ul>
 *   <li>{@code configured=false} —— 服务端没配地图 key。这是<b>部署状态</b>，
 *       不是用户的错，前端应「隐藏地址回填能力」而不是弹红条；</li>
 *   <li>{@code found=false} —— key 配了但腾讯没给出结果（海上坐标 / 无结果 / 超时）。</li>
 * </ul>
 * 用错误码表达这两件事会让前端只能靠 {@code code != 0} 一刀切，
 * 而管理端的全局拦截器对 {@code code != 0} 是<b>弹 Message 并中断</b>的 ——
 * 运营每次点地图都弹一次「系统繁忙」，功能就没法用了。
 *
 * @param configured 服务端是否已配置地图 key
 * @param found      是否解析到地址（false 时除 configured 外全为 null）
 * @param city       城市
 * @param district   区县
 * @param address    标准地址
 * @param recommend  推荐地址（更像人话，前端优先回填它）
 * @param longitude  请求的经度（<b>原样回显</b>，不回传腾讯纠偏后的点 —— 否则地图上的钉子会自己跳走）
 * @param latitude   请求的纬度
 */
@Schema(description = "逆地理编码响应")
public record MapGeocodeVo(

        @Schema(description = "服务端是否已配置地图 key；false 时前端应隐藏地址回填")
        boolean configured,

        @Schema(description = "是否解析到地址")
        boolean found,

        @Schema(description = "城市，如 上海市")
        String city,

        @Schema(description = "区县，如 青浦区")
        String district,

        @Schema(description = "标准地址")
        String address,

        @Schema(description = "推荐地址（前端优先回填）")
        String recommend,

        @Schema(description = "经度（原样回显请求值）")
        BigDecimal longitude,

        @Schema(description = "纬度（原样回显请求值）")
        BigDecimal latitude) {
}
