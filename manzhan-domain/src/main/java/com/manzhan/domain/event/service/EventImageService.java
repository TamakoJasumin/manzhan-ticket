package com.manzhan.domain.event.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.EventImage;
import com.manzhan.domain.event.mapper.EventImageMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 活动详情图集（{@code event_image}）：写侧。
 *
 * <p><b>为什么是「整组替换」而不是逐条 CRUD</b>：图集是一个<b>有序列表</b>，
 * 排序、删中间一张、插到第 2 位 —— 逐条接口要把这些操作都翻译成 sort 重排，
 * 前端每次都要发 N 个请求且中途失败就造成脏顺序。
 * 管理端本来就持有完整数组（拖完顺序一起提交），整组替换 = 一次事务、一个结果。
 *
 * <p><b>为什么本类不碰缓存</b>：详情缓存（{@code EventBrowseService#detailCacheKey}）由
 * {@code EventBrowseService#evictCaches} 负责失效。若本类反向注入它，会形成
 * 「读服务 → 写服务 → 读服务」的环（EventBrowseService 要读图集）。
 * 故缓存失效由调用方（管理端 Controller）在替换成功后显式触发。
 */
@Service
@RequiredArgsConstructor
public class EventImageService {

    private static final Logger log = LoggerFactory.getLogger(EventImageService.class);

    /** 单活动图集上限。够覆盖「主视觉 + 场地图 + 分区图 + 往届照」，再多首屏没必要。 */
    public static final int MAX_IMAGES = 9;

    private final EventImageMapper eventImageMapper;

    /**
     * 读取活动图集（按 sort 升序）。
     *
     * @param eventId 活动 ID
     * @return 图片地址列表；无图返回空列表（不返回 null，调用方可直接 for-each）
     */
    public List<String> listUrls(Long eventId) {
        if (eventId == null) {
            return List.of();
        }
        List<EventImage> rows = eventImageMapper.selectList(new LambdaQueryWrapper<EventImage>()
                .eq(EventImage::getEventId, eventId)
                .orderByAsc(EventImage::getSort)
                .orderByAsc(EventImage::getId));
        List<String> urls = new ArrayList<>(rows.size());
        for (EventImage row : rows) {
            if (row.getImageUrl() != null && !row.getImageUrl().isBlank()) {
                urls.add(row.getImageUrl());
            }
        }
        return urls;
    }

    /**
     * 整组替换某个活动的图集。
     *
     * <p>顺序即数组顺序（下标作为 {@code sort}）。空数组 = 清空图集。
     *
     * @param eventId 活动 ID
     * @param urls    有序图片地址
     * @return 落库后的地址列表（已去除空白项）
     * @throws BizException 超过 {@link #MAX_IMAGES} 张时抛 41026
     */
    @Transactional(rollbackFor = Exception.class)
    public List<String> replace(Long eventId, List<String> urls) {
        List<String> clean = new ArrayList<>();
        if (urls != null) {
            for (String url : urls) {
                if (url != null && !url.isBlank()) {
                    clean.add(url.trim());
                }
            }
        }
        if (clean.size() > MAX_IMAGES) {
            throw new BizException(41026, "详情图最多 " + MAX_IMAGES + " 张");
        }

        eventImageMapper.delete(new LambdaQueryWrapper<EventImage>().eq(EventImage::getEventId, eventId));
        for (int i = 0; i < clean.size(); i++) {
            EventImage row = new EventImage();
            row.setEventId(eventId);
            row.setImageUrl(clean.get(i));
            row.setSort(i);
            eventImageMapper.insert(row);
        }
        log.info("event.image replace eventId={} count={}", eventId, clean.size());
        return clean;
    }

    /**
     * 删除某活动的全部图集（活动被物理删除时联动；当前管理端只下架不删，留作保险）。
     *
     * @param eventId 活动 ID
     * @return 删除条数
     */
    @Transactional(rollbackFor = Exception.class)
    public int deleteByEvent(Long eventId) {
        return eventImageMapper.delete(
                new LambdaQueryWrapper<EventImage>().eq(EventImage::getEventId, eventId));
    }
}
