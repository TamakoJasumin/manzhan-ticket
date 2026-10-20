package com.manzhan.api.admin.service;

import com.manzhan.api.admin.dto.pass.PassCardView;
import com.manzhan.api.admin.util.PassCardQrRenderer;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.error.CTicketErrorCode;
import com.manzhan.domain.ticket.mapper.PassMapper;
import com.manzhan.domain.ticket.service.PassService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 实体通行证打印物料装配（2026-10-20，配合「系统打印二维码」流程）。
 *
 * <p><b>业务背景</b>：报名审核（或签到）发证后，持证人并不知道自己有证；
 * 展前运营按批次打印实体卡，线下发卡，当天扫卡上的二维码核验身份。
 * 因此「打印」不是后台运维动作，而是**发证链路的最后一公里**。
 *
 * <p><b>拒绝打印 {@code VOIDED}</b>：作废证（转借/冒用被吊销）若还能打出新卡，
 * 等于给了一个绕过吊销的出口 —— 旧卡作废、新卡照样能扫。这一条比「方便运营补打」重要。
 *
 * <p>不写库：打印是只读动作。实体证号（{@code physical_pass_no}）仍由主办方
 * 在发卡时录入/预制，不在打印时凭空生成 —— 凭空生成会让「同活动内不可重号」
 * 这条约束失去线下核对的意义。
 */
@Service
public class PassCardService {

    /** 单次打印张数上限（A4 一页 12 张，100 张约 9 页；再多说明选错了） */
    private static final int MAX_BATCH = 100;

    /** 打印用二维码像素边长：300dpi 下约 34mm，扫得动且不糊 */
    private static final int QR_PIXEL_SIZE = 400;

    private final PassMapper passMapper;
    private final EventMapper eventMapper;

    public PassCardService(PassMapper passMapper, EventMapper eventMapper) {
        this.passMapper = passMapper;
        this.eventMapper = eventMapper;
    }

    /** 单张制卡。 */
    public PassCardView cardOf(Long passId) {
        Pass pass = passId == null ? null : passMapper.selectById(passId);
        if (pass == null) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        Event event = eventMapper.selectById(pass.getEventId());
        return toCard(pass, event);
    }

    /**
     * 批量制卡。
     *
     * <p>去重且保持入参顺序（{@link LinkedHashSet}）：运营按表格勾选顺序发卡时，
     * 打印页顺序与屏幕一致，现场点数不会乱。
     *
     * @param passIds 通行证 ID 列表
     */
    public List<PassCardView> cardsOf(List<Long> passIds) {
        if (passIds == null || passIds.isEmpty()) {
            throw new BizException(40002, "请至少选择 1 张通行证");
        }
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(passIds));
        if (distinct.size() > MAX_BATCH) {
            throw new BizException(40002, "单次最多打印 " + MAX_BATCH + " 张，请分批");
        }
        List<Pass> passes = passMapper.selectBatchIds(distinct);
        if (passes.isEmpty()) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        Map<Long, Event> events = eventMapper.selectBatchIds(
                        passes.stream().map(Pass::getEventId).distinct().toList())
                .stream().collect(Collectors.toMap(Event::getId, e -> e, (a, b) -> a));
        // 按入参顺序输出：selectBatchIds 的返回顺序不保证
        Map<Long, Pass> byId = passes.stream()
                .collect(Collectors.toMap(Pass::getId, p -> p, (a, b) -> a));
        List<PassCardView> cards = new ArrayList<>(distinct.size());
        for (Long id : distinct) {
            Pass pass = byId.get(id);
            if (pass != null) {
                cards.add(toCard(pass, events.get(pass.getEventId())));
            }
        }
        return cards;
    }

    // ==================== 内部 ====================

    private PassCardView toCard(Pass pass, Event event) {
        if (Pass.STATUS_VOIDED.equals(pass.getStatus())) {
            throw new BizException(40002,
                    "通行证 " + pass.getPassNo() + " 已作废，不能打印实体证");
        }
        if (pass.getQrToken() == null || pass.getQrToken().isBlank()) {
            // 历史数据兜底：没有码的证打出来也扫不了，早报错好过打一叠废卡
            throw new BizException(40002,
                    "通行证 " + pass.getPassNo() + " 缺少二维码，请检查发证记录");
        }
        return new PassCardView(
                pass.getId(),
                pass.getPassNo(),
                PassService.passTypeName(pass.getType()),
                event == null ? null : event.getTitle(),
                pass.getRealnameMask(),
                pass.getOrgName(),
                pass.getValidStart(),
                pass.getValidEnd(),
                pass.getStatus(),
                PassService.statusText(pass.getStatus()),
                PassCardQrRenderer.renderBase64Png(pass.getQrToken(), QR_PIXEL_SIZE));
    }
}
