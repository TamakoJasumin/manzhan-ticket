package com.manzhan.api.admin.field;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.field.entity.FieldEvent;
import com.manzhan.domain.field.entity.FieldEventLog;
import com.manzhan.domain.field.error.FieldEventErrorCode;
import com.manzhan.domain.field.model.FieldEventItem;
import com.manzhan.domain.field.service.FieldEventService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 现场事件工单的状态机与幂等（V2 · B1）。
 *
 * <h3>为什么连库跑，而不是 mock</h3>
 * 这里的风险全在**数据库约束与并发语义**上：{@code uk_field_event_idem} 能不能挡住连点、
 * {@code version} 乐观锁能不能挡住两个人同时认领、{@code @Transactional} 下轨迹会不会丢。
 * Mock 掉 Mapper 等于把这些全测掉，只剩下「方法名对不对」。
 *
 * <h3>跑在独立库上</h3>
 * {@code manzhan_ticket_verify} 是专供迁移与领域测试的空库（V1 + V2 已手工灌入，
 * 故这里关掉 Flyway）。**不碰**开发库 —— 开发库里的现场工单是演示数据，
 * 被测试写脏之后「看板上的数对不上」会变成一次假故障排查。
 *
 * <p>前置：见 {@code scripts/verify-migration.sh}（建库 + 灌 V1/V2）。
 * 只是本地开发便利，不作为 CI 依赖。
 */
@SpringBootTest(properties = {
        // 必须用 jdbc:mariadb:// —— 本地 profile 的 driver-class-name 是
        // org.mariadb.jdbc.Driver，它不认 jdbc:mysql:// 前缀（启动时才会炸，编译期看不出）
        "spring.datasource.url=jdbc:mariadb://127.0.0.1:3306/manzhan_ticket_verify"
                + "?useUnicode=true&characterEncoding=utf8&useSSL=false",
        "spring.flyway.enabled=false"
})
@Transactional
class FieldEventServiceTest {

    private static final long BASE = 8200000000000000000L;
    private static final long REPORTER = 9001L;
    private static final long HANDLER = 9002L;

    @Autowired
    private FieldEventService service;
    @Autowired
    private EventMapper eventMapper;

    @Test
    @DisplayName("创建幂等：同一 clientRequestId 连提两次只有一张单")
    void 创建幂等() {
        long eventId = newEvent(BASE + 1);
        FieldEventService.CreateCommand cmd = cmd(eventId, "idem-001");

        FieldEventItem first = service.create(REPORTER, "现场A", cmd);
        FieldEventItem second = service.create(REPORTER, "现场A", cmd);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.eventNo()).isEqualTo(first.eventNo());
        // 轨迹也只有一条 CREATE
        assertThat(second.logs()).hasSize(1);
        // 设备标识必须真的落库。
        // 「字段通了但值为空」是本项目已经踩过两次的静默失效形态（另两次是
        // transfer 的 source 与安卓未采集 device_id）；这里用断言锁住，
        // 避免将来有人重构 create 时把它当无用参数删掉。
        assertThat(first.deviceId()).isEqualTo("test-device");
    }

    @Test
    @DisplayName("状态机：认领 → 处理 → 标记解决 → 确认；越级流转被拒")
    void 状态机完整链路() {
        long eventId = newEvent(BASE + 2);
        FieldEventItem created = service.create(REPORTER, "现场A", cmd(eventId, "idem-101"));
        assertThat(created.status()).isEqualTo(FieldEvent.STATUS_PENDING);

        // 待分派直接「标记解决」是非法的（必须先有人处理）
        assertThatThrownBy(() -> service.resolve(created.id(), HANDLER, "现场B", "直接结"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldEventErrorCode.STATUS_NOT_ALLOWED.code()));

        FieldEventItem claimed = service.claim(created.id(), HANDLER, "现场B", "idem-102");
        assertThat(claimed.status()).isEqualTo(FieldEvent.STATUS_CLAIMED);
        assertThat(claimed.assigneeAdminId()).isEqualTo(HANDLER);

        // 没写处理记录就解决 → 41408
        assertThatThrownBy(() -> service.resolve(created.id(), HANDLER, "现场B", "完事"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldEventErrorCode.HANDLE_REQUIRED.code()));

        FieldEventItem handling = service.handle(created.id(), HANDLER, "现场B",
                "已引导至人工通道", "idem-103");
        assertThat(handling.status()).isEqualTo(FieldEvent.STATUS_HANDLING);

        FieldEventItem resolved = service.resolve(created.id(), HANDLER, "现场B", "已放行");
        assertThat(resolved.status()).isEqualTo(FieldEvent.STATUS_PENDING_CONFIRM);

        FieldEventItem confirmed = service.confirm(created.id(), REPORTER, "现场A");
        assertThat(confirmed.status()).isEqualTo(FieldEvent.STATUS_RESOLVED);
        assertThat(confirmed.resolveTime()).isNotNull();

        // 终态之后任何动作都应被拒
        assertThatThrownBy(() -> service.close(created.id(), HANDLER, "现场B", "再关一次"))
                .isInstanceOf(BizException.class);

        // 轨迹：CREATE / CLAIM / HANDLE / RESOLVE / CONFIRM
        assertThat(confirmed.logs()).extracting(FieldEventItem.LogItem::action)
                .containsExactly(
                        FieldEventLog.ACTION_CREATE,
                        FieldEventLog.ACTION_CLAIM,
                        FieldEventLog.ACTION_HANDLE,
                        FieldEventLog.ACTION_RESOLVE,
                        FieldEventLog.ACTION_CONFIRM);
    }

    @Test
    @DisplayName("关闭必须写原因；升级只打标记不跳状态")
    void 关闭与升级() {
        long eventId = newEvent(BASE + 3);
        FieldEventItem created = service.create(REPORTER, "现场A", cmd(eventId, "idem-201"));

        assertThatThrownBy(() -> service.close(created.id(), HANDLER, "现场B", "  "))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldEventErrorCode.CLOSE_REASON_REQUIRED.code()));

        FieldEventItem escalated = service.escalate(created.id(), HANDLER, "现场B", "排队 80 人");
        assertThat(escalated.escalated()).isTrue();
        // 升级不改状态
        assertThat(escalated.status()).isEqualTo(FieldEvent.STATUS_PENDING);

        FieldEventItem closed = service.close(created.id(), HANDLER, "现场B", "重复提交");
        assertThat(closed.status()).isEqualTo(FieldEvent.STATUS_CLOSED);
        assertThat(closed.closeReason()).isEqualTo("重复提交");
    }

    @Test
    @DisplayName("可见范围：无全量权限时只能看自己发起的或指派给自己的")
    void 可见范围裁剪() {
        long eventId = newEvent(BASE + 4);
        FieldEventItem mine = service.create(REPORTER, "现场A", cmd(eventId, "idem-301"));

        // 无关的人看详情 → 41406
        assertThatThrownBy(() -> service.detail(mine.id(), 9999L, false))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(FieldEventErrorCode.NO_ACCESS.code()));

        // 发起人自己能看
        assertThat(service.detail(mine.id(), REPORTER, false).id()).isEqualTo(mine.id());
        // 有全量权限的人能看
        assertThat(service.detail(mine.id(), 9999L, true).id()).isEqualTo(mine.id());

        // 认领后，负责人也能看
        service.claim(mine.id(), HANDLER, "现场B", "idem-302");
        assertThat(service.detail(mine.id(), HANDLER, false).id()).isEqualTo(mine.id());

        // 计数同样按范围裁剪：无关的人看到 0 条未完结
        Map<String, Object> otherView = service.summary(eventId, 9999L, false);
        assertThat(((Number) otherView.get("openCount")).longValue()).isZero();
        Map<String, Object> ownerView = service.summary(eventId, REPORTER, false);
        assertThat(((Number) ownerView.get("openCount")).longValue()).isEqualTo(1L);
        Map<String, Object> adminView = service.summary(eventId, 9999L, true);
        assertThat(((Number) adminView.get("openCount")).longValue()).isEqualTo(1L);
    }

    // ==================== 夹具 ====================

    private FieldEventService.CreateCommand cmd(long eventId, String idem) {
        return new FieldEventService.CreateCommand(
                eventId, null, null, "A1 入口",
                FieldEvent.TYPE_DEVICE, FieldEvent.SEVERITY_P3,
                "A1 口扫码枪连不上", "换了根线也不行", null,
                FieldEvent.SOURCE_PHONE, "test-device", idem);
    }

    private long newEvent(long id) {
        Event event = new Event();
        event.setId(id);
        event.setTitle("【B1测试】现场事件-" + id);
        event.setCoverUrl("/api/public/file/test-cover.png");
        event.setEventType(Event.TYPE_TICKET);
        event.setStartTime(LocalDateTime.now().minusHours(2));
        event.setEndTime(LocalDateTime.now().plusHours(8));
        event.setStatus(Event.STATUS_ON_SALE);
        eventMapper.insert(event);
        return id;
    }
}
