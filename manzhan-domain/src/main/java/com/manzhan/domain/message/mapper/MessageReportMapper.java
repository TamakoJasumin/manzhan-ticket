package com.manzhan.domain.message.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.message.entity.MessageReport;

/**
 * 留言举报 Mapper（MSG-07/08，ADM-I04）。
 *
 * <p>MSG-07 的「举报量排序」通过 {@link #selectMaps} + {@code GROUP BY message_id}
 * 完成（见 {@code MessageReportService} 的口径注释），因此本接口无需自定义 SQL，
 * 沿用 MyBatis-Plus 的通用方法即可。
 */
public interface MessageReportMapper extends BaseMapper<MessageReport> {
}
