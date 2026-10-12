package com.manzhan.domain.storage.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.storage.entity.FileObject;
import com.manzhan.domain.storage.mapper.FileObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文件对象台账门面（表 {@code file_object}）。
 *
 * <h3>★ 本类只做台账，不做删除决策</h3>
 * <p>「哪些文件可以删」由管理端的任务 {@code FileObjectGcJob} 决定，
 * 本类只提供三样东西：登记、刷新访问时间、捞候选。
 * 把决策放在 Web 层的任务里、判定数据放在这里，是为了让本类在
 * <b>两个应用都能注入</b>（上传入口在 C 端与管理端各一个），
 * 而决策逻辑与「唯一执行方是管理端」这一纪律绑在一起。
 *
 * <h3>★ 项目纪律：填充列一律用 Wrapper 显式 set</h3>
 * <p>本项目所有带 {@code updated_at} 的表都用 {@code LambdaUpdateWrapper} 显式
 * {@code set(...getUpdatedAt, now)}，不走 {@code updateById(entity)}：
 * {@code MetaObjectHandler#updateFill} 用的是 {@code strictUpdateFill}
 * —— 只有字段为 null 时才填，而 {@code updateById} 传进去的 entity 通常是
 * 从库里读出来的（字段非 null）⇒ 旧值被原样回写、{@code updated_at} 永不前进。
 * 这一点已在 {@code docs/archive/QA-ADMIN-RESIDUAL-VERIFY-2026-10-08.md} 里被记为
 * P2-1 缺陷并修过一次，本类沿用修好的写法，不重复踩。
 */
@Service
public class FileObjectService {

    private static final Logger log = LoggerFactory.getLogger(FileObjectService.class);

    /** 未登记时使用的 bizType（管理端两段键产物无对应目录段）。 */
    public static final String BIZ_ADMIN_UPLOAD = "admin-upload";

    private final FileObjectMapper fileObjectMapper;
    private final StorageProperties storageProperties;

    public FileObjectService(FileObjectMapper fileObjectMapper,
                             StorageProperties storageProperties) {
        this.fileObjectMapper = fileObjectMapper;
        this.storageProperties = storageProperties;
    }

    /**
     * 上传登记。
     *
     * <p><b>幂等口径</b>：{@code object_key} 上有唯一键 {@code uk_fo_object_key}，
     * 而键是服务端 UUID 生成的，理论上不会重复；但客户端重试会带着同一个键再走一遍，
     * 此时若盲目 insert 会撞唯一键抛 {@code DuplicateKeyException} ——
     * 而台账是<b>辅助设施</b>，不该因为它让用户的上传失败。
     * 故先查后写，查到就更新元信息（幂等），
     * 并对并发竞态留下的 DuplicateKeyException 兜底降级为 warn。
     *
     * <p><b>★ 登记失败绝不抛出到调用方</b>：上传本身已经落盘成功了，
     * 台账只是为将来的回收提供依据。为台账失败而回滚用户上传，
     * 是把「治理设施」的故障转嫁成业务不可用，得不偿失。
     * 后果只是「该文件没进 GC 候选」—— 少回收一个文件，与上传失败相比可忽略。
     *
     * <p><b>★ 重复登记时绝不动 {@code created_at}</b>：GC 的「创建超 N 天」
     * 以 {@code created_at} 为准，被刷新会让文件永远不过期。
     *
     * @param command 登记信息
     * @return 落库可用的地址（{@code objectUrl}）；台账失败时返回 {@code null}
     *         —— 调用方<b>不应</b>因此判上传失败
     */
    @Transactional(rollbackFor = Exception.class)
    public String register(RegisterCommand command) {
        if (command == null || isBlank(command.objectKey())) {
            return null;
        }
        try {
            FileObject existing = fileObjectMapper.selectOne(new LambdaQueryWrapper<FileObject>()
                    .eq(FileObject::getObjectKey, command.objectKey())
                    .last("LIMIT 1"));
            LocalDateTime now = LocalDateTime.now();
            if (existing != null) {
                // 幂等更新：只刷新「可能变了的」元信息，不动 created_at
                fileObjectMapper.update(null, new LambdaUpdateWrapper<FileObject>()
                        .eq(FileObject::getObjectKey, command.objectKey())
                        .set(FileObject::getSha256, command.sha256())
                        .set(FileObject::getFileName, command.fileName())
                        .set(FileObject::getFileSize, command.fileSize())
                        .set(FileObject::getContentType, command.contentType())
                        .set(FileObject::getUpdatedAt, now));
                return existing.getObjectUrl();
            }

            FileObject entity = new FileObject();
            entity.setObjectKey(command.objectKey());
            entity.setSha256(command.sha256());
            entity.setBizType(isBlank(command.bizType()) ? BIZ_ADMIN_UPLOAD : command.bizType());
            entity.setObjectUrl(isBlank(command.objectUrl()) ? command.objectKey() : command.objectUrl());
            entity.setFileName(command.fileName());
            entity.setFileSize(command.fileSize());
            entity.setContentType(command.contentType());
            entity.setStorageType(storageProperties.getType());
            entity.setRefCount(0);
            entity.setCreatedBy(command.createdBy());
            fileObjectMapper.insert(entity);
            return entity.getObjectUrl();
        } catch (DuplicateKeyException ex) {
            // 并发下同一 objectKey 双写：唯一键兜底，台账保持幂等
            log.warn("文件台账重复登记已忽略（objectKey 唯一键兜底）: {}", command.objectKey());
            return command.objectUrl();
        } catch (RuntimeException ex) {
            log.error("文件台账登记失败（不影响上传结果）: objectKey={}", command.objectKey(), ex);
            return null;
        }
    }

    /**
     * 刷新「最近一次签发访问地址」的时刻。
     *
     * <p><b>口径 = 签发即计访问</b>，而不是「真的被下载过」。
     * 原因：本地存储的下载端点是 {@code LocalFileController}，
     * 它在 common 里、拿不到领域层依赖，无法回写；
     * 而签发时刻已经能表达「这个文件正在被人查阅」，
     * 用它做保留依据<b>偏保守</b>（会让文件活得更久），
     * 这正是我们想要的取舍 —— 漏判的代价是误删证件影像，多留的代价只是磁盘。
     *
     * <p><b>不抛错</b>：行不存在（历史文件未补登记）时返回 {@code false}，
     * 调用方无需处理；写失败也只记日志。
     *
     * @param objectKey 存储相对键
     * @return 命中并刷新的行数为 1 时返回 true
     */
    public boolean touchAccess(String objectKey) {
        if (isBlank(objectKey)) {
            return false;
        }
        try {
            LocalDateTime now = LocalDateTime.now();
            return fileObjectMapper.update(null, new LambdaUpdateWrapper<FileObject>()
                    .eq(FileObject::getObjectKey, objectKey)
                    .set(FileObject::getLastAccessAt, now)
                    .set(FileObject::getUpdatedAt, now)) > 0;
        } catch (RuntimeException ex) {
            log.warn("刷新文件最近访问时间失败（已忽略）: objectKey={}", objectKey, ex);
            return false;
        }
    }

    /**
     * 捞 GC 候选：<b>创建已超期</b> 且 <b>近期无访问</b> 且 <b>提示计数为 0</b> 的行。
     *
     * <p><b>这只是「候选」，不是「可删」</b>：真正判定还要过
     * {@code FileReferenceChecker} 的引用实时扫描。
     * 这里带上 {@code ref_count = 0} 只是为了<b>提前剪掉显然还在被用的</b>，
     * 属于「便宜的过滤器」；正确性不依赖它。
     *
     * <p><b>分页 limit 的用意</b>：一轮最多处理 N 条，把单轮耗时封顶。
     * 剩下的留给第二天 —— GC 是「慢慢收敛」的过程，不需要一夜之间清完。
     *
     * @param createdBefore 创建时间早于此的行才算候选（即「已存在 retentionDays 天」）
     * @param accessBefore  最近访问时间早于此（或从未访问）才算「近期无访问」
     * @param limit         本轮最多返回条数
     * @return 候选行（按创建时间升序，先回收最老的）
     */
    public List<FileObject> collectGcCandidates(LocalDateTime createdBefore,
                                                LocalDateTime accessBefore,
                                                int limit) {
        return fileObjectMapper.selectList(new LambdaQueryWrapper<FileObject>()
                .eq(FileObject::getRefCount, 0)
                .lt(FileObject::getCreatedAt, createdBefore)
                .and(w -> w.isNull(FileObject::getLastAccessAt)
                        .or().lt(FileObject::getLastAccessAt, accessBefore))
                .orderByAsc(FileObject::getCreatedAt)
                .last("LIMIT " + Math.max(limit, 1)));
    }

    /**
     * 逻辑删除台账行（<b>必须在物理文件删除成功之后调用</b>）。
     *
     * <p>顺序不可反：先删记录再删文件，一旦删文件失败就留下
     * 「记录指向一个不存在的文件」—— 读时 404 且<b>永不再被 GC 扫到</b>，
     * 问题就此沉淀；而先删文件失败只是留下一个下轮还会再试的孤儿文件，可自愈。
     *
     * @param objectKey 存储相对键
     * @return 是否命中并置位
     */
    public boolean softDeleteByKey(String objectKey) {
        if (isBlank(objectKey)) {
            return false;
        }
        try {
            return fileObjectMapper.update(null, new LambdaUpdateWrapper<FileObject>()
                    .eq(FileObject::getObjectKey, objectKey)
                    .set(FileObject::getDeleted, 1)
                    .set(FileObject::getUpdatedAt, LocalDateTime.now())) > 0;
        } catch (RuntimeException ex) {
            log.error("逻辑删除文件台账行失败: objectKey={}", objectKey, ex);
            return false;
        }
    }

    /**
     * 台账登记命令。
     *
     * @param objectKey   存储相对键（唯一锚点）
     * @param sha256      内容 SHA-256
     * @param objectUrl   落库可直接使用的地址（敏感图传裸 objectKey）
     * @param bizType     业务目录类型；为空按 {@link #BIZ_ADMIN_UPLOAD} 处理
     * @param fileName    原始文件名
     * @param fileSize    文件大小（字节）
     * @param contentType 客户端上报的 MIME
     * @param createdBy   上传人（C 端 user.id / 管理端 admin_user.id）
     */
    public record RegisterCommand(
            String objectKey,
            String sha256,
            String objectUrl,
            String bizType,
            String fileName,
            Long fileSize,
            String contentType,
            Long createdBy) {
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}