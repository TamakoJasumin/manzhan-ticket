package com.manzhan.domain.signup.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.storage.FileStorage;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.signup.entity.SignupMaterial;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupMaterialMapper;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.storage.service.FileObjectService;
import com.manzhan.domain.signup.model.MaterialAccessTrace;
import com.manzhan.domain.signup.model.MaterialDownloadView;
import com.manzhan.domain.signup.model.SignupMaterialView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理端报名材料服务（API-SIG-08 材料列表 / API-SIG-09 材料下载，ADM-H04）。
 *
 * <p><b>与 {@code SignupService} 的边界</b>：{@code SignupService} 是「项目配置 / 审核 /
 * 导出 / 后台签到」；本类是<b>只读的材料访问</b>，且带「签名 URL + 留痕」的强约束。
 * 两者不共用方法（{@code SignupService#materialsOf} 返回的是<b>裸 objectKey</b>，
 * 直接用于管理端响应会把 objectKey 泄露给前端，故另起本类做换签）。
 *
 * <h3>为什么必须留痕（ADM-H04 硬要求）</h3>
 * 报名材料含身份证件、cos 作品集、任职证明等<b>敏感个人信息</b>。
 * 「谁在什么时候下载了谁的证件照片」属于合规审计必查项，
 * 因此<b>每一次签发下载地址都写一条审计</b>，而不是只在首次查看时记一次。
 *
 * <h3>★ 为什么留痕走接口注入而不是直接依赖 admin Mapper</h3>
 * 本类位于 {@code com.manzhan.domain.signup.service}，<b>会被 C 端组件扫描</b>；
 * 而 {@code AdminOperationLogMapper} 属于 {@code com.manzhan.domain.admin.mapper}，
 * C 端的 {@code @MapperScan} 白名单<b>故意不含</b>该包
 * （见 {@code MiniAppApplication} 的三段式 excludeFilters 与 §A.3）。
 * 若本类直接注入它，C 端启动期依赖注入必然失败 ——
 * 这正是 {@code UserAdminService} / {@code MessageReportService} 被单独排除的原因。
 * 故本类只声明一个<b>零依赖的 {@link MaterialAccessTracer} 接口</b>，
 * 由管理端提供实现（写 {@code admin_operation_log}）；
 * C 端没有实现也不报错（{@link ObjectProvider} 注入，取不到时降级为仅日志）。
 */
@Service
public class SignupMaterialService {

    private static final Logger log = LoggerFactory.getLogger(SignupMaterialService.class);

    /** 契约要求「签名 URL 有效期 ≤ 30 分钟」 */
    private static final long MAX_SIGN_TTL_SECONDS = 1800L;

    private final SignupRecordMapper signupRecordMapper;
    private final SignupMaterialMapper signupMaterialMapper;
    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;

    /** 文件台账（V3）：签发签名 URL 时刷新 last_access_at，供 GC 判断「近期是否仍被查阅」。 */
    private final FileObjectService fileObjectService;

    private final ObjectProvider<MaterialAccessTracer> tracerProvider;

    public SignupMaterialService(SignupRecordMapper signupRecordMapper,
                                 SignupMaterialMapper signupMaterialMapper,
                                 FileStorage fileStorage,
                                 StorageProperties storageProperties,
                                 FileObjectService fileObjectService,
                                 ObjectProvider<MaterialAccessTracer> tracerProvider) {
        this.signupRecordMapper = signupRecordMapper;
        this.signupMaterialMapper = signupMaterialMapper;
        this.fileStorage = fileStorage;
        this.storageProperties = storageProperties;
        this.fileObjectService = fileObjectService;
        this.tracerProvider = tracerProvider;
    }

    // ==================== API-SIG-08 资质材料列表 ====================

    /**
     * 资质材料列表（<b>每条都换签</b>，有效期 ≤ 30 分钟）。
     *
     * <p>契约示例的响应体是分页结构（{@code list / total / pageNum / pageSize}），
     * 但 ADM-H04 的材料量级很小（单个报名记录通常 1~5 份），
     * 且<b>不提供分页参数</b>（路径里只有 recordId），故一次性返回全部，
     * 由 Controller 用 {@code PageResult} 包装以贴合契约示例。
     *
     * @param recordId 报名记录 id（不存在抛 40050）
     * @return 材料列表（含签名 URL）
     */
    public List<SignupMaterialView> materials(Long recordId) {
        requireRecord(recordId);
        List<SignupMaterial> materials = listMaterials(recordId);
        long ttl = signTtl();
        return materials.stream()
                .map(material -> new SignupMaterialView(
                        material.getId(),
                        material.getMaterialType(),
                        material.getMaterialName(),
                        presign(material.getFileUrl(), ttl),
                        material.getFileName(),
                        material.getFileSize(),
                        material.getFileType()))
                .toList();
    }

    /**
     * 签发签名 URL 并刷新台账访问时间。
     *
     * <p><b>为什么两处签发都要过这里</b>：材料列表（SIG-08）与材料下载（SIG-09）
     * 是「有人正在查阅这份证件」的两个观测点。GC 的保留判据之一是
     * 「近 90 天是否仍被访问」，若只在下载时记录，会漏掉
     * 「管理端反复打开材料列表比对」这种真实使用形态。
     *
     * <p>刷新失败不影响签发（{@code touchAccess} 内部只记日志）：
     * 漏记一次访问的后果只是文件多留 90 天，而让台账故障阻断审核是不可接受的。
     */
    private String presign(String objectKey, long ttl) {
        fileObjectService.touchAccess(objectKey);
        return fileStorage.presignedUrl(objectKey, ttl);
    }

    // ==================== API-SIG-09 材料下载（签名 URL + 留痕） ====================

    /**
     * 签发材料下载地址并<b>留痕</b>。
     *
     * <p>契约要求「返回 302 重定向到 OSS 签名 URL，或返回签名 URL（{@code data.downloadUrl}）」。
     * 本实现选<b>后者</b>：302 会让浏览器地址栏发生跳转，
     * 前端拿不到 {@code expiresIn} 且无法统一处理「签名过期后重新获取」；
     * 返回 URL 前端可在需要时（如预览失败）自行重试获取。
     *
     * <p><b>留痕失败不阻断业务</b>：审计写入异常只记 error 日志。
     * 理由：让管理员因为「日志表故障」而看不到材料，是把可观测性问题的代价转嫁给了业务可用性；
     * 且审计失败会在日志与监控里明确暴露，不会静默丢失。
     *
     * @param materialId 材料 id
     * @param operatorId 操作人 admin_user.id
     * @param operatorName 操作人姓名
     * @param ip         操作 IP
     * @return 签名 URL 与有效期
     * @throws BizException 40050（材料不存在）
     */
    public MaterialDownloadView downloadUrl(Long materialId, Long operatorId,
                                            String operatorName, String ip) {
        SignupMaterial material = signupMaterialMapper.selectById(materialId);
        if (material == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        long ttl = signTtl();
        String url = presign(material.getFileUrl(), ttl);
        trace(material, operatorId, operatorName, ip);
        return new MaterialDownloadView(url, ttl);
    }

    // ==================== 内部 ====================

    /**
     * 签名 URL 有效期：取配置的 {@code urlTtlSeconds} 与契约上限 30 分钟的<b>较小者</b>。
     *
     * <p>配置若被误设成 7 天，契约的「≤ 30 分钟」约束仍必须成立 ——
     * 故这里做硬上限裁剪，而不是信任配置。
     */
    private long signTtl() {
        long configured = storageProperties.getUrlTtlSeconds();
        if (configured <= 0) {
            return MAX_SIGN_TTL_SECONDS;
        }
        return Math.min(configured, MAX_SIGN_TTL_SECONDS);
    }

    private void requireRecord(Long recordId) {
        SignupRecord record = signupRecordMapper.selectById(recordId);
        if (record == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
    }

    private List<SignupMaterial> listMaterials(Long recordId) {
        return signupMaterialMapper.selectList(new LambdaQueryWrapper<SignupMaterial>()
                .eq(SignupMaterial::getSignupRecordId, recordId)
                .orderByAsc(SignupMaterial::getSort)
                .orderByAsc(SignupMaterial::getId));
    }

    /** 写访问留痕；无 tracer 实现（C 端）或写入失败时降级为仅日志。 */
    private void trace(SignupMaterial material, Long operatorId, String operatorName, String ip) {
        MaterialAccessTrace trace = new MaterialAccessTrace(material.getId(),
                material.getSignupRecordId(), operatorId, operatorName, ip,
                material.getFileName(), material.getMaterialType(), LocalDateTime.now());
        MaterialAccessTracer tracer = tracerProvider.getIfAvailable();
        if (tracer == null) {
            // C 端场景：没有管理端审计实现，仅记日志（不抛错）
            log.info("材料访问（无审计实现，仅日志）：{}", trace);
            return;
        }
        try {
            tracer.record(trace);
        } catch (RuntimeException ex) {
            // 纪律：审计失败不得影响业务可用性（与 OperationLogAspect 的纪律 2 一致）
            log.error("写材料访问留痕失败（已忽略，不阻断下载）：materialId={}",
                    material.getId(), ex);
        }
    }

    /**
     * 材料访问留痕的落地接口（<b>零 Spring / 零 Mapper 依赖</b>）。
     *
     * <p>管理端提供实现（写 {@code admin_operation_log}）；
     * C 端不提供，故本接口在 C 端无实现也不会启动失败。
     */
    public interface MaterialAccessTracer {

        /**
         * 记录一次材料访问。
         *
         * @param trace 访问痕迹（材料 / 报名记录 / 操作人 / IP / 时间）
         */
        void record(MaterialAccessTrace trace);
    }
}