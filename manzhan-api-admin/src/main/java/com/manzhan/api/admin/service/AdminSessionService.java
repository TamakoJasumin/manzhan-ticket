package com.manzhan.api.admin.service;

import com.manzhan.api.admin.dto.auth.SessionItem;
import com.manzhan.api.admin.dto.auth.SessionListVo;
import com.manzhan.api.admin.security.AdminTokenStore;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.error.AdminErrorCode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 在线设备与会话吊销（AUTH-10 / AUTH-11 / AUTH-12，MOBILE-APP-MVP §8.2）。
 *
 * <p><b>权限口径：只操作自己</b> —— 与 {@code PUT /auth/password}、
 * {@code PUT /auth/profile} 同一条线：「操作自己」不需要权限点，登录即可。
 * 因此<b>没有</b>任何 {@code @admAuth.has(...)}，也<b>不</b>接受外部传入的 adminId：
 * 所有方法的 {@code adminId} 都取自 {@code SecurityContextHolder}，
 * 请求里能控制的只有「目标 sid」，而目标 sid 又会先在<b>自己的</b>会话索引里查 ——
 * 越权吊销别人的会话在数据层面就不成立。
 *
 * <p><b>当前会话为什么不许从这里下线</b>：本接口的语义是「踢别的设备」。
 * 允许踢自己会与 {@code /auth/logout} 语义重叠，且前端「当前设备」那一行的
 * 按钮应当显示为「退出登录」而不是「下线」—— 两个入口做同一件事，
 * 迟早出现「点了下线却没清本地 refreshToken」的半登出状态。
 */
@Service
public class AdminSessionService {

    private final AdminTokenStore tokenStore;

    public AdminSessionService(AdminTokenStore tokenStore) {
        this.tokenStore = tokenStore;
    }

    /**
     * 在线设备列表。
     *
     * <p>排序：当前会话置顶，其余按最近活跃时间倒序（现场最想看到的是「别的谁还挂着」，
     * 把它压到列表底部等于让用户滚动）。
     */
    public SessionListVo list(Long adminId, String currentSid) {
        List<SessionItem> items = new ArrayList<>();
        for (String sid : tokenStore.aliveSessions(adminId)) {
            AdminTokenStore.SessionMeta meta = tokenStore.readMeta(adminId, sid);
            items.add(new SessionItem(
                    sid,
                    meta == null ? null : meta.deviceId(),
                    meta == null ? null : meta.deviceName(),
                    meta == null ? null : meta.ip(),
                    meta == null ? null : meta.loginAtText(),
                    meta == null ? null : meta.lastSeenAtText(),
                    sid.equals(currentSid)));
        }
        items.sort(Comparator
                .comparing(SessionItem::current).reversed()
                .thenComparing(SessionItem::lastSeenAt,
                        Comparator.nullsLast(Comparator.reverseOrder())));
        return new SessionListVo(items, items.size());
    }

    /**
     * 吊销指定会话（AUTH-11）。
     *
     * <p>边界（契约明写，逐条对应）：
     * <ul>
     *   <li><b>不踢自己</b> → {@code 40002}，提示走退出登录；</li>
     *   <li><b>踢已失效 / 不属于自己的 sid → 幂等 200</b>。幂等的理由：
     *       设备列表本身可能已经过期（另一端刚好登出），此时报错只会让用户反复点；
     *       而「不属于自己」与「不存在」在这个接口里本就无法区分，也不该区分 ——
     *       区分开就等于告诉调用者「这个 sid 存在，只是不是你的」；</li>
     *   <li><b>sid 为空</b> → {@code 40075}（唯一会返回它的情形：请求本身是坏的）。</li>
     * </ul>
     *
     * @return 是否真的吊销了一个活着的会话（false = 幂等空操作）
     */
    public boolean revoke(Long adminId, String currentSid, String sid) {
        if (sid == null || sid.isBlank()) {
            throw new BizException(AdminErrorCode.SESSION_NOT_FOUND);
        }
        if (sid.equals(currentSid)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR,
                    "当前登录设备请使用「退出登录」下线");
        }
        if (!tokenStore.isAlive(adminId, sid)) {
            return false;
        }
        tokenStore.removeSession(adminId, sid);
        return true;
    }

    /**
     * 吊销除当前会话外的全部会话（AUTH-12，「退出其他所有设备」）。
     *
     * @return 实际吊销数量（客户端的「已下线 N 台设备」用它）
     */
    public int revokeOthers(Long adminId, String currentSid) {
        return tokenStore.revokeOthers(adminId, currentSid);
    }
}
