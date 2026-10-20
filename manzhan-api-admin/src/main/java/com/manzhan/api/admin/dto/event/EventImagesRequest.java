package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * EVT-15 保存活动详情图集（横屏多图）。
 *
 * <p><b>整组替换</b>：请求体就是「保存后的完整顺序」，服务端先清空再按数组下标写 sort。
 * 不做增量，是因为图集的排序本身就是一组相对关系，增量接口无法表达
 * 「把第 3 张拖到第 1 位」而不重排全部。
 *
 * <p>空数组 = 清空图集（合法，表示详情页退回单图封面）。
 *
 * @param images 有序图片地址（站内相对路径或外链），最多 9 张
 */
@Schema(description = "活动详情图集（整组替换）")
public record EventImagesRequest(

        @Schema(description = "有序图片地址；最多 9 张，空数组表示清空",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "images 不能为空数组以外的空值")
        @Size(max = 9, message = "详情图最多 9 张")
        List<@Size(max = 512, message = "图片地址不超过 512 字符") String> images) {
}
