package com.manzhan.domain.event.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 活动详情图集（表 {@code event_image}，唯一写入方：管理端）。
 *
 * <p><b>与 {@code event.cover_url} 的分工</b>：
 * <ul>
 *   <li>{@code cover_url} = 列表 / 分享卡片的 3:4 竖版封面，一张；</li>
 *   <li>本表 = 详情页图头的<b>横屏（16:9）多图</b>，按 {@code sort} 升序横滑。</li>
 * </ul>
 * 两者不互相兜底：详情页没有横图时，前端自己决定要不要退回封面（当前是退回，并裁切）。
 *
 * <p>写入方式为「整组替换」（见 {@code EventImageService#replace}），
 * 所以本表没有单条更新的语义，{@code sort} 直接取数组下标。
 */
@Getter
@Setter
@TableName("event_image")
public class EventImage extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 所属活动 event.id */
    private Long eventId;

    /** 图片地址（站内相对路径或外链，≤512） */
    private String imageUrl;

    /** 展示顺序，升序 */
    private Integer sort;
}
