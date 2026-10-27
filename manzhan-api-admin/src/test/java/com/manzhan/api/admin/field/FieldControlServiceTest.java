package com.manzhan.api.admin.field;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.field.entity.FieldArea;
import com.manzhan.domain.field.entity.FieldControlAck;
import com.manzhan.domain.field.entity.FieldControlOrder;
import com.manzhan.domain.field.error.FieldControlErrorCode;
import com.manzhan.domain.field.mapper.FieldAreaMapper;
import com.manzhan.domain.field.model.FieldControlItem;
import com.manzhan.domain.field.service.FieldControlService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 限流协同的状态机、双人确认与到期置位（V2 · B2）。
 *
 * <p>与 {@code FieldEventServiceTest} 同一套隔离策略：跑在 {@code manzhan_ticket_verify}
 * （V1+V2+V3 已灌入，Flyway 关闭），{@code @Transactional} 全程回滚。
 *
 * <h3>为什么这几条必须测</h3>
 * <ul>
 *   <li><b>发起人不能自己确认</b> —— 否则「双人确认」退化成点两下；</li>
 *   <li><b>未确认不能回报执行</b> —— 否则整条审批链可以被绕过；</li>
 *   <li><b>到期必须显式置位</b> —— 「静默延长」和「当成已解除」都会让现场按错误状态放人。</li>
 * </ul>
 */
@SpringBootTest(properties = {
        // 必须 jdbc:mariadb://：本地 profile 的 driver 是 org.mariadb.jdbc.Driver，
        // 它不认 jdbc:mysql:// 前缀（编译期无感，启动才炸）
        "spring.datasource.url=jdbc:mariadb://127.0.0.1:3306/manzhan_ticket_verify"
                + "?useUnicode=true&characterEncoding=utf8&useSSL=false",
        "spring.flyway.enabled=false"
})
@Transactional
class FieldControlServiceTest {

    private static final long BASE = 8300000000000000000L;
    private static final long INITIATOR = 9101L;
    private static final long CONFIRMER = 9102L;
    private static final long REPORTER = 9103L;

    @Autowired
    private FieldControlService service;
    @Autowired
    private EventMapper eventMapper;
    @Autowired
    private FieldAreaMapper areaMapper;

    @Test
    @DisplayName("发起：全场+L2 需第二人确认；指定入口+L1 不需要；同幂等键只有一条")
    void 发起与确认判定() {
        long eventId = newEvent(BASE + 1);
        long areaId = newArea(BASE + 11, eventId, "A1", "A1 入口");

        // 全场 + L2 → 需要确认
        FieldControlItem highRisk = service.create(INITIATOR, "发起人", cmd(
                eventId, FieldControlOrder.SCOPE_ALL, null, FieldControlOrder.LEVEL_L2, "idem-c1"));
        assertThat(highRisk.requireConfirmer()).isTrue();
        assertThat(highRisk.status()).isEqualTo(FieldControlOrder.STATUS_ISSUED);
        assertThat(highRisk.stateText()).contains("待第二人确认");

        // 同幂等键重复提交 → 同一条
        FieldControlItem again = service.create(INITIATOR, "发起人", cmd(
                eventId, FieldControlOrder.SCOPE_ALL, null, FieldControlOrder.LEVEL_L2, "idem-c1"));
        assertThat(again.id()).isEqualTo(highRisk.id());
        assertThat(again.controlNo()).isEqualTo(highRisk.controlNo());

        // 指定入口 + L1 → 不需要确认
        FieldControlItem lowRisk = service.create(INITIATOR, "发起人", cmd(
                eventId, FieldControlOrder.SCOPE_AREA, List.of(areaId),
                FieldControlOrder.LEVEL_L1, "idem-c2"));
        assertThat(lowRisk.requireConfirmer()).isFalse();
        assertThat(lowRisk.areaNames()).contains("A1 入口");
        assertThat(lowRisk.stateText()).contains("待现场回报");
    }

    @Test
    @DisplayName("双人确认：发起人自己确认被拒；他人确认成功；重复确认被拒")
    void 双人确认() {
        long eventId = newEvent(BASE + 2);
        FieldControlItem created = service.create(INITIATOR, "发起人", cmd(
                eventId, FieldControlOrder.SCOPE_ALL, null, FieldControlOrder.LEVEL_L3, "idem-c3"));

        // 发起人自己确认 → 41507
        assertThatThrownBy(() -> service.confirm(created.id(), INITIATOR, "发起人"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldControlErrorCode.CONFIRM_SELF.code()));

        FieldControlItem confirmed = service.confirm(created.id(), CONFIRMER, "另一位负责人");
        assertThat(confirmed.status()).isEqualTo(FieldControlOrder.STATUS_CONFIRMED);
        assertThat(confirmed.confirmerName()).isEqualTo("另一位负责人");
        assertThat(confirmed.stateText()).isEqualTo("已确认 · 待现场回报");

        // 重复确认 → 41508
        assertThatThrownBy(() -> service.confirm(created.id(), CONFIRMER, "另一位负责人"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldControlErrorCode.ALREADY_CONFIRMED.code()));
    }

    @Test
    @DisplayName("回报：未确认不能报执行；确认后可报；FAILED 必须写原因；重复回执幂等")
    void 现场回报() {
        long eventId = newEvent(BASE + 3);
        FieldControlItem created = service.create(INITIATOR, "发起人", cmd(
                eventId, FieldControlOrder.SCOPE_ALL, null, FieldControlOrder.LEVEL_L2, "idem-c4"));

        // 未确认就报「已执行」→ 41506（绕过审批）
        assertThatThrownBy(() -> service.ack(created.id(), REPORTER, "现场",
                FieldControlAck.ACK_EXECUTED, null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldControlErrorCode.CONFIRM_REQUIRED.code()));

        // 「已收到」不受确认限制 —— 收到就是收到
        FieldControlItem received = service.ack(created.id(), REPORTER, "现场",
                FieldControlAck.ACK_RECEIVED, "已在 A1 就位");
        assertThat(received.receivedCount()).isEqualTo(1);

        // 重复点「已收到」：幂等，不新增第二条
        FieldControlItem again = service.ack(created.id(), REPORTER, "现场",
                FieldControlAck.ACK_RECEIVED, "已在 A1 就位");
        assertThat(again.acks()).hasSize(1);

        service.confirm(created.id(), CONFIRMER, "另一位负责人");

        // FAILED 无原因 → 41509
        assertThatThrownBy(() -> service.ack(created.id(), REPORTER, "现场",
                FieldControlAck.ACK_FAILED, "  "))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldControlErrorCode.FAIL_REASON_REQUIRED.code()));

        FieldControlItem executed = service.ack(created.id(), REPORTER, "现场",
                FieldControlAck.ACK_EXECUTED, "已按每 30 秒 10 人放行");
        assertThat(executed.status()).isEqualTo(FieldControlOrder.STATUS_EXECUTED);
        assertThat(executed.stateText()).isEqualTo("现场已回报执行");
        // 回执：RECEIVED + EXECUTED
        assertThat(executed.acks()).hasSize(2);
    }

    @Test
    @DisplayName("到期：过了 plan_end_time 且未解除 → EXPIRED；已解除的不被覆写")
    void 到期置位() {
        long eventId = newEvent(BASE + 4);
        LocalDateTime past = LocalDateTime.now().minusHours(2);

        // 一条已过期未解除
        FieldControlItem expired = service.create(INITIATOR, "发起人", new FieldControlService.CreateCommand(
                eventId, null, FieldControlOrder.SCOPE_ALL, null, FieldControlOrder.LEVEL_L1,
                FieldControlOrder.REASON_CAPACITY, "超容量", null,
                past, past.plusMinutes(30), "idem-c5"));

        // 一条同样过期但已解除（不应被覆写成 EXPIRED）
        FieldControlItem released = service.create(INITIATOR, "发起人", new FieldControlService.CreateCommand(
                eventId, null, FieldControlOrder.SCOPE_AREA,
                List.of(newArea(BASE + 41, eventId, "B1", "B1 入口")),
                FieldControlOrder.LEVEL_L1, FieldControlOrder.REASON_CAPACITY, "超容量", null,
                past, past.plusMinutes(30), "idem-c6"));
        service.release(released.id(), INITIATOR, "发起人", "已恢复正常");

        int rows = service.expireOverdue();
        assertThat(rows).isEqualTo(1);

        FieldControlItem after = service.detail(expired.id());
        assertThat(after.status()).isEqualTo(FieldControlOrder.STATUS_EXPIRED);
        assertThat(after.stateText()).contains("需复核");

        FieldControlItem releasedAfter = service.detail(released.id());
        assertThat(releasedAfter.status()).isEqualTo(FieldControlOrder.STATUS_RELEASED);

        // 已到期后不能再回报
        assertThatThrownBy(() -> service.ack(expired.id(), REPORTER, "现场",
                FieldControlAck.ACK_RECEIVED, null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldControlErrorCode.ALREADY_CLOSED.code()));
    }

    // ==================== 夹具 ====================

    private FieldControlService.CreateCommand cmd(long eventId, String scope, List<Long> areaIds,
                                                  String level, String idem) {
        return new FieldControlService.CreateCommand(
                eventId, null, scope, areaIds, level,
                FieldControlOrder.REASON_CAPACITY, "A 馆接近容量上限", "每 30 秒放 10 人",
                LocalDateTime.now().minusMinutes(5), LocalDateTime.now().plusHours(1), idem);
    }

    private long newEvent(long id) {
        Event event = new Event();
        event.setId(id);
        event.setTitle("【B2测试】限流-" + id);
        event.setCoverUrl("/api/public/file/test-cover.png");
        event.setEventType(Event.TYPE_TICKET);
        event.setStartTime(LocalDateTime.now().minusHours(2));
        event.setEndTime(LocalDateTime.now().plusHours(8));
        event.setStatus(Event.STATUS_ON_SALE);
        eventMapper.insert(event);
        return id;
    }

    private long newArea(long id, long eventId, String code, String name) {
        FieldArea area = new FieldArea();
        area.setId(id);
        area.setEventId(eventId);
        area.setCode(code);
        area.setName(name);
        area.setType(FieldArea.TYPE_ENTRANCE);
        area.setParentId(0L);
        area.setSort(0);
        area.setStatus(FieldArea.STATUS_ENABLED);
        areaMapper.insert(area);
        return id;
    }
}
