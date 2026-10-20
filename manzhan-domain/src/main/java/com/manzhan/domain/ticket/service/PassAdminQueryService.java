package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.mapper.PassMapper;
import com.manzhan.domain.ticket.model.PassAdminItem;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 管理端「通行证发放记录」查询（V7 新增，只读）。
 *
 * <p><b>为什么不复用 {@link PassService}</b>：那个类是 C 端视图装配（按 userId 隔离、
 * 带 {@code verifiedToday} / {@code entryCredentialNote} 等现场文案）。管理端要的是
 * 「跨用户、跨活动、按来源与状态筛」的全量视图，两套查询条件与字段完全不同，
 * 混在一个类里会让 {@code userId} 到底是隔离条件还是筛选条件变得需要读注释才知道。
 *
 * <p><b>本类只读</b>：发证仍走「报名联动」（{@code PassIssueService}）与「申证审核」
 * （{@code PassApplyAdminService}）两条链，不在管理端提供「凭空建证」的入口 ——
 * 通行证是实名资质凭证，绕过前两条链建证会让来源与审核痕迹都无法追溯。
 */
@Service
public class PassAdminQueryService {

    private final PassMapper passMapper;
    private final EventMapper eventMapper;
    private final UserMapper userMapper;

    public PassAdminQueryService(PassMapper passMapper,
                                 EventMapper eventMapper,
                                 UserMapper userMapper) {
        this.passMapper = passMapper;
        this.eventMapper = eventMapper;
        this.userMapper = userMapper;
    }

    /**
     * 发放记录分页。
     *
     * <p>筛选语义：活动 / 类型 / 状态为精确匹配；{@code keyword} 同时模糊匹配
     * {@code pass_no} 与 {@code realname_mask} —— 现场对账时运营手里通常是
     * 「证号」或「持证人姓名」其中之一，让他在一个输入框里粘任一值即可。
     *
     * @param eventId  活动（可空）
     * @param type     类型（可空）
     * @param status   状态（可空）
     * @param keyword  证号 / 姓名脱敏（可空）
     */
    public Page<PassAdminItem> pagePasses(Long eventId, String type, String status,
                                          String keyword, PageQuery query) {
        LambdaQueryWrapper<Pass> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(Pass::getEventId, eventId);
        }
        if (type != null && !type.isBlank()) {
            wrapper.eq(Pass::getType, type.trim());
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Pass::getStatus, status.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(Pass::getPassNo, kw).or().like(Pass::getRealnameMask, kw));
        }
        wrapper.orderByDesc(Pass::getCreatedAt).orderByDesc(Pass::getId);
        Page<Pass> page = passMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        return toItemPage(page);
    }

    // ==================== 装配 ====================

    private Page<PassAdminItem> toItemPage(Page<Pass> page) {
        List<Pass> records = page.getRecords();
        Page<PassAdminItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        if (records.isEmpty()) {
            result.setRecords(List.of());
            return result;
        }
        Map<Long, Event> events = eventMapper.selectBatchIds(
                        records.stream().map(Pass::getEventId).distinct().toList())
                .stream().collect(Collectors.toMap(Event::getId, e -> e, (a, b) -> a));
        Map<Long, User> users = userMapper.selectBatchIds(
                        records.stream().map(Pass::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
        result.setRecords(records.stream().map(pass -> {
            Event event = events.get(pass.getEventId());
            User user = users.get(pass.getUserId());
            return new PassAdminItem(
                    pass.getId(),
                    pass.getPassNo(),
                    pass.getType(),
                    PassService.passTypeName(pass.getType()),
                    pass.getEventId(),
                    event == null ? null : event.getTitle(),
                    pass.getUserId(),
                    user == null ? null : user.getUserNo(),
                    user == null ? null : user.getNickname(),
                    pass.getRealnameMask(),
                    pass.getPhysicalPassNo(),
                    pass.getValidStart(),
                    pass.getValidEnd(),
                    pass.getStatus(),
                    PassService.statusText(pass.getStatus()),
                    pass.getVerifyCount() == null ? 0 : pass.getVerifyCount(),
                    pass.getSource(),
                    PassService.sourceText(pass.getSource()),
                    pass.getCreatedAt());
        }).toList());
        return result;
    }
}
