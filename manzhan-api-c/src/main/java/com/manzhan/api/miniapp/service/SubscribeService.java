package com.manzhan.api.miniapp.service;

import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.domain.config.WxProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 订阅消息模板下发与授权记录（API-C-119）。
 *
 * <p><b>为什么在 api-c 而不是 domain</b>：订阅消息属于微信侧能力，
 * 与 {@code UserPhoneService} 同理 —— 微信相关实现只在 C 端，
 * 下沉到共享层会让 api-admin 因缺 Bean 启动失败。
 *
 * <h3>关于「授权记录」为什么记在 Redis</h3>
 * <p>微信的订阅消息授权是<b>一次性</b>的：用户点一次「允许」只覆盖一次推送，
 * 用完即失效。因此这里记的不是「用户已授权」，而是「用户<b>本次</b>已授权过」。
 * 用 Redis 带 TTL 表达这种易失语义，比写进用户表更符合实际；
 * 将来 {@code signup-notify} 定时任务消费它时，也能自然地「用过就删」。
 */
@Service
public class SubscribeService {

    /** 授权记录 TTL：与「一次授权覆盖一次推送」的语义匹配，不设永久 */
    private static final Duration GRANT_TTL = Duration.ofDays(30);

    private final WxProperties wxProperties;
    private final StringRedisTemplate redisTemplate;

    public SubscribeService(WxProperties wxProperties, StringRedisTemplate redisTemplate) {
        this.wxProperties = wxProperties;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 取某场景的订阅消息模板 ID，并记录本次授权。
     *
     * <p><b>模板未配置时返回空列表而不是报错</b>：模板 ID 需运营在微信后台申请，
     * 没申请下来就下发空列表，前端据此不弹授权窗 ——
     * 比下发一个微信侧不存在的模板 ID（调用会直接报错）诚实。
     *
     * @param scene 场景（如 {@code SIGNUP_RESULT}）
     * @return 模板 ID 列表；未配置时为空列表
     */
    public List<String> templates(Long userId, String scene) {
        String templateId = wxProperties.getSubscribeTemplates() == null
                ? null
                : wxProperties.getSubscribeTemplates().get(scene);
        List<String> ids = (templateId == null || templateId.isBlank())
                ? List.of()
                : List.of(templateId.trim());

        if (!ids.isEmpty()) {
            redisTemplate.opsForValue().set(grantKey(userId, scene), "1", GRANT_TTL);
        }
        return ids;
    }

    private String grantKey(Long userId, String scene) {
        return RedisPrefix.c("user:" + userId + ":subscribe:" + scene);
    }
}
