package com.manzhan.domain.marketing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.marketing.entity.Coupon;
import com.manzhan.domain.marketing.entity.CouponGrant;
import com.manzhan.domain.marketing.entity.RedeemCode;
import com.manzhan.domain.marketing.mapper.CouponGrantMapper;
import com.manzhan.domain.marketing.mapper.CouponMapper;
import com.manzhan.domain.marketing.mapper.RedeemCodeMapper;
import com.manzhan.domain.marketing.model.CouponGrantResult;
import com.manzhan.domain.marketing.model.RedeemCodeBatch;
import com.manzhan.domain.marketing.model.RedeemCodeGenerateResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 营销资产领域服务（MKT-01 ~ MKT-09，ADM-K01 ~ K04）。
 *
 * <p><b>错误码口径</b>：契约 §3 未给营销划分专属号段（408xx 是留言、410xx 是活动），
 * 因此本服务<b>不新造错误码</b>，统一复用：
 * <ul>
 *   <li>{@code 40002} 参数不合法（券类型 / 折扣参数 / 生成数量 / 状态值不合法）
 *       —— 与契约 §6.1 给 MKT-02/04/07 标注的主要错误码一致；</li>
 *   <li>{@code 40050} 记录不存在（券 / 兑换码查不到）—— 与 MKT-03/09 标注一致。</li>
 * </ul>
 *
 * <p><b>金额单位</b>：一律「分」；折扣率用「折 ×10」整数表示（85 = 8.5 折）。
 *
 * <p><b>导出</b>：MKT-08 不在此处落盘，由控制器把数据源函数交给
 * {@code ExportTaskService}（export_type = REDEEM_CODE）统一走异步任务 + 水印通道。
 */
@Service
public class MarketingService {

    /** 兑换码字符集：剔除 0/O/1/I 等易混淆字符，避免用户抄错 */
    private static final char[] CODE_ALPHABET =
            "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    /** 单个兑换码长度 */
    private static final int CODE_LENGTH = 12;

    /** 单次生成上限（契约未规定，取管理端常用批量上限，避免一次生成百万行拖垮实例） */
    public static final int MAX_GENERATE_COUNT = 10000;

    /** 单次发放上限 */
    public static final int MAX_GRANT_COUNT = 5000;

    private static final DateTimeFormatter BATCH_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CouponMapper couponMapper;
    private final CouponGrantMapper couponGrantMapper;
    private final RedeemCodeMapper redeemCodeMapper;

    public MarketingService(CouponMapper couponMapper,
                            CouponGrantMapper couponGrantMapper,
                            RedeemCodeMapper redeemCodeMapper) {
        this.couponMapper = couponMapper;
        this.couponGrantMapper = couponGrantMapper;
        this.redeemCodeMapper = redeemCodeMapper;
    }

    // ==================== 优惠券模板（MKT-01 ~ MKT-03） ====================

    /** MKT-01：优惠券模板分页（keyword 匹配券名）。 */
    public Page<Coupon> pageCoupons(String keyword, String status, String couponType, PageQuery query) {
        LambdaQueryWrapper<Coupon> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Coupon::getCouponName, keyword);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Coupon::getStatus, status);
        }
        if (couponType != null && !couponType.isBlank()) {
            wrapper.eq(Coupon::getCouponType, couponType);
        }
        wrapper.orderByDesc(Coupon::getCreatedAt).orderByDesc(Coupon::getId);
        return couponMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** 按 id 取券，不存在抛 40050（MKT-03/04 前置校验）。 */
    public Coupon requireCoupon(Long id) {
        Coupon coupon = couponMapper.selectById(id);
        if (coupon == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return coupon;
    }

    /**
     * MKT-02：新增 / 编辑优惠券模板（body 带 id 即编辑）。
     *
     * @return 券 ID
     */
    @Transactional
    public Long saveCoupon(Long operatorId, Long id, String couponName, String couponType,
                           Integer discountAmount, Integer discountRate, Integer minAmount,
                           Integer maxDiscount, Integer totalCount, Integer perLimit,
                           String scopeType, String scopeIds, LocalDateTime validStartTime,
                           LocalDateTime validEndTime, String remark, Long version) {
        assertCouponParams(couponType, discountAmount, discountRate, minAmount, maxDiscount);
        if (validStartTime != null && validEndTime != null && !validStartTime.isBefore(validEndTime)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "有效期开始时间必须早于结束时间");
        }
        if (id == null) {
            Coupon coupon = new Coupon();
            coupon.setCouponName(couponName);
            coupon.setCouponType(couponType);
            coupon.setDiscountAmount(discountAmount);
            coupon.setDiscountRate(discountRate);
            coupon.setMinAmount(minAmount == null ? 0 : minAmount);
            coupon.setMaxDiscount(maxDiscount);
            coupon.setTotalCount(totalCount == null ? 0 : totalCount);
            coupon.setIssuedCount(0);
            coupon.setUsedCount(0);
            coupon.setPerLimit(perLimit == null ? 1 : perLimit);
            coupon.setScopeType(scopeType == null || scopeType.isBlank() ? Coupon.SCOPE_ALL : scopeType);
            coupon.setScopeIds(scopeIds);
            coupon.setValidStartTime(validStartTime);
            coupon.setValidEndTime(validEndTime);
            // 新建默认停用：避免「刚建好就被领」的误发事故，启用须显式走 MKT-03
            coupon.setStatus(Coupon.STATUS_DISABLED);
            coupon.setRemark(remark);
            coupon.setCreatedBy(operatorId);
            coupon.setUpdatedBy(operatorId);
            couponMapper.insert(coupon);
            return coupon.getId();
        }
        Coupon exist = requireCoupon(id);
        exist.setCouponName(couponName);
        exist.setCouponType(couponType);
        exist.setDiscountAmount(discountAmount);
        exist.setDiscountRate(discountRate);
        exist.setMinAmount(minAmount == null ? 0 : minAmount);
        exist.setMaxDiscount(maxDiscount);
        exist.setTotalCount(totalCount == null ? 0 : totalCount);
        exist.setPerLimit(perLimit == null ? 1 : perLimit);
        exist.setScopeType(scopeType == null || scopeType.isBlank() ? Coupon.SCOPE_ALL : scopeType);
        exist.setScopeIds(scopeIds);
        exist.setValidStartTime(validStartTime);
        exist.setValidEndTime(validEndTime);
        exist.setRemark(remark);
        exist.setVersion(version);
        exist.setUpdatedBy(operatorId);
        if (couponMapper.updateById(exist) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        return exist.getId();
    }

    /** MKT-03：启用 / 停用模板。 */
    @Transactional
    public void updateCouponStatus(Long operatorId, Long id, String status) {
        if (!Coupon.STATUS_ENABLED.equals(status) && !Coupon.STATUS_DISABLED.equals(status)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "状态只能为 ENABLED 或 DISABLED");
        }
        Coupon coupon = requireCoupon(id);
        coupon.setStatus(status);
        coupon.setUpdatedBy(operatorId);
        if (couponMapper.updateById(coupon) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    // ==================== 优惠券发放（MKT-04 / MKT-05） ====================

    /**
     * MKT-04：定向 / 批量发放（幂等）。
     *
     * <p><b>幂等实现</b>：{@code grantNo} 由「券 ID + 批次号 + 用户 ID」确定性拼出，
     * 命中 uk_coupon_grant_no 即视为「已发放」并跳过，重复提交不会多发。
     *
     * @param userIds 目标用户；单人为定向（TARGETED），多人为批量（BATCH）
     */
    @Transactional
    public CouponGrantResult grantCoupons(Long operatorId, Long couponId, List<Long> userIds,
                                          String batchNo, String remark) {
        Coupon coupon = requireCoupon(couponId);
        if (!Coupon.STATUS_ENABLED.equals(coupon.getStatus())) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "优惠券未启用，不可发放");
        }
        if (userIds == null || userIds.isEmpty()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "请至少选择一位发放用户");
        }
        if (userIds.size() > MAX_GRANT_COUNT) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "单次发放不能超过 " + MAX_GRANT_COUNT + " 人");
        }
        boolean targeted = userIds.size() == 1 && (batchNo == null || batchNo.isBlank());
        String effectiveBatchNo = targeted ? "" : (batchNo == null || batchNo.isBlank()
                ? "CB" + LocalDateTime.now().format(BATCH_TIME) + randomSuffix(4) : batchNo);
        String grantType = targeted ? CouponGrant.GRANT_TARGETED : CouponGrant.GRANT_BATCH;

        int granted = 0;
        int skipped = 0;
        LocalDateTime now = LocalDateTime.now();
        int perLimit = coupon.getPerLimit() == null ? 1 : coupon.getPerLimit();
        for (Long userId : userIds) {
            if (userId == null) {
                skipped++;
                continue;
            }
            String grantNo = "CG-" + couponId + "-" + effectiveBatchNo + "-" + userId;
            Long exists = couponGrantMapper.selectCount(
                    new LambdaQueryWrapper<CouponGrant>().eq(CouponGrant::getGrantNo, grantNo));
            if (exists != null && exists > 0) {
                skipped++;
                continue;
            }
            // 每人限领：统计该用户在该券下已发放（含作废）的张数
            Long owned = couponGrantMapper.selectCount(
                    new LambdaQueryWrapper<CouponGrant>()
                            .eq(CouponGrant::getCouponId, couponId)
                            .eq(CouponGrant::getUserId, userId));
            if (owned != null && owned >= perLimit) {
                skipped++;
                continue;
            }
            // 发行总量：0 表示不限量
            if (coupon.getTotalCount() != null && coupon.getTotalCount() > 0
                    && coupon.getIssuedCount() != null
                    && coupon.getIssuedCount() >= coupon.getTotalCount()) {
                skipped++;
                continue;
            }
            CouponGrant grant = new CouponGrant();
            grant.setGrantNo(grantNo);
            grant.setCouponId(couponId);
            grant.setCouponName(coupon.getCouponName());
            grant.setUserId(userId);
            grant.setBatchNo(effectiveBatchNo.isEmpty() ? null : effectiveBatchNo);
            grant.setGrantType(grantType);
            grant.setGrantAmount(resolveGrantAmount(coupon));
            grant.setStatus(CouponGrant.STATUS_UNUSED);
            grant.setGrantTime(now);
            grant.setOperatorId(operatorId);
            grant.setRemark(remark);
            grant.setCreatedBy(operatorId);
            grant.setUpdatedBy(operatorId);
            couponGrantMapper.insert(grant);
            granted++;
            coupon.setIssuedCount((coupon.getIssuedCount() == null ? 0 : coupon.getIssuedCount()) + 1);
        }
        if (granted > 0) {
            coupon.setUpdatedBy(operatorId);
            couponMapper.updateById(coupon);
        }
        return new CouponGrantResult(effectiveBatchNo, granted, skipped);
    }

    /** MKT-05：发放记录分页。 */
    public Page<CouponGrant> pageGrants(Long couponId, Long userId, String status,
                                        String batchNo, PageQuery query) {
        LambdaQueryWrapper<CouponGrant> wrapper = new LambdaQueryWrapper<>();
        if (couponId != null) {
            wrapper.eq(CouponGrant::getCouponId, couponId);
        }
        if (userId != null) {
            wrapper.eq(CouponGrant::getUserId, userId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(CouponGrant::getStatus, status);
        }
        if (batchNo != null && !batchNo.isBlank()) {
            wrapper.eq(CouponGrant::getBatchNo, batchNo);
        }
        wrapper.orderByDesc(CouponGrant::getGrantTime).orderByDesc(CouponGrant::getId);
        return couponGrantMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    // ==================== 兑换码（MKT-06 ~ MKT-09） ====================

    /**
     * MKT-06：兑换码批次列表。
     *
     * <p>{@code redeem_code} 是「一码一行」，批次维度由 {@code GROUP BY batch_no} 聚合得出
     * （取舍见 {@link RedeemCode} 类注释）。列名为常量字符串而非用户输入，
     * 不存在 SQL 注入面。
     */
    public Page<RedeemCodeBatch> pageRedeemBatches(String batchNo, String status, PageQuery query) {
        QueryWrapper<RedeemCode> wrapper = new QueryWrapper<>();
        if (batchNo != null && !batchNo.isBlank()) {
            wrapper.eq("batch_no", batchNo);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq("`status`", status);
        }
        wrapper.select(
                        "batch_no AS batch_no",
                        "batch_name AS batch_name",
                        "coupon_id AS coupon_id",
                        "coupon_name AS coupon_name",
                        "COUNT(*) AS total_count",
                        "SUM(CASE WHEN `status` = '" + RedeemCode.STATUS_USED + "' THEN 1 ELSE 0 END) AS used_count",
                        "SUM(CASE WHEN `status` = '" + RedeemCode.STATUS_UNUSED + "' THEN 1 ELSE 0 END) AS unused_count",
                        "SUM(CASE WHEN `status` = '" + RedeemCode.STATUS_VOIDED + "' THEN 1 ELSE 0 END) AS voided_count",
                        "MIN(created_at) AS created_at",
                        "MIN(valid_start_time) AS valid_start_time",
                        "MAX(valid_end_time) AS valid_end_time")
                .groupBy("batch_no", "batch_name", "coupon_id", "coupon_name")
                .orderByDesc("MIN(created_at)");
        IPage<Map<String, Object>> raw = redeemCodeMapper.selectMapsPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        Page<RedeemCodeBatch> result = new Page<>(raw.getCurrent(), raw.getSize(), raw.getTotal());
        List<RedeemCodeBatch> batches = new ArrayList<>(raw.getRecords().size());
        for (Map<String, Object> row : raw.getRecords()) {
            batches.add(toBatch(row));
        }
        result.setRecords(batches);
        return result;
    }

    /**
     * MKT-07：批量生成兑换码（码值唯一不可猜）。
     *
     * <p>码值由 {@link SecureRandom} 从剔除易混淆字符的字母表生成，
     * 并在批次内做一次内存去重；最终唯一性由 uk_redeem_code 兜底。
     */
    @Transactional
    public RedeemCodeGenerateResult generateRedeemCodes(Long operatorId, String batchName,
                                                        Long couponId, Integer count,
                                                        LocalDateTime validStartTime,
                                                        LocalDateTime validEndTime, String remark) {
        if (batchName == null || batchName.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "请输入批次名称");
        }
        if (count == null || count <= 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "生成数量必须大于 0");
        }
        if (count > MAX_GENERATE_COUNT) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "单次生成不能超过 " + MAX_GENERATE_COUNT + " 个");
        }
        if (validStartTime != null && validEndTime != null && !validStartTime.isBefore(validEndTime)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "有效期开始时间必须早于结束时间");
        }
        String couponName = null;
        if (couponId != null) {
            couponName = requireCoupon(couponId).getCouponName();
        }
        String batchNo = "RC" + LocalDateTime.now().format(BATCH_TIME) + randomSuffix(4);
        int created = 0;
        for (String code : newCodeList(count)) {
            RedeemCode redeemCode = new RedeemCode();
            redeemCode.setBatchNo(batchNo);
            redeemCode.setBatchName(batchName);
            redeemCode.setCode(code);
            redeemCode.setCouponId(couponId);
            redeemCode.setCouponName(couponName);
            redeemCode.setStatus(RedeemCode.STATUS_UNUSED);
            redeemCode.setValidStartTime(validStartTime);
            redeemCode.setValidEndTime(validEndTime);
            redeemCode.setOperatorId(operatorId);
            redeemCode.setRemark(remark);
            redeemCode.setCreatedBy(operatorId);
            redeemCode.setUpdatedBy(operatorId);
            redeemCodeMapper.insert(redeemCode);
            created++;
        }
        return new RedeemCodeGenerateResult(batchNo, created);
    }

    /** MKT-08：按批次导出兑换码的数据源（未删除的全部码，按批次内顺序）。 */
    public List<RedeemCode> listRedeemCodesForExport(String batchNo, String status) {
        LambdaQueryWrapper<RedeemCode> wrapper = new LambdaQueryWrapper<>();
        if (batchNo != null && !batchNo.isBlank()) {
            wrapper.eq(RedeemCode::getBatchNo, batchNo);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(RedeemCode::getStatus, status);
        }
        wrapper.orderByAsc(RedeemCode::getId);
        return redeemCodeMapper.selectList(wrapper);
    }

    /** MKT-09：作废未使用的兑换码（已使用 / 已作废的码拒绝操作）。 */
    @Transactional
    public void voidRedeemCode(Long operatorId, Long id) {
        RedeemCode code = redeemCodeMapper.selectById(id);
        if (code == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        if (!RedeemCode.STATUS_UNUSED.equals(code.getStatus())) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "仅未使用的兑换码可作废");
        }
        code.setStatus(RedeemCode.STATUS_VOIDED);
        code.setOperatorId(operatorId);
        code.setUpdatedBy(operatorId);
        if (redeemCodeMapper.updateById(code) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    // ==================== 内部工具 ====================

    /** 券参数自洽校验：类型与优惠参数必须匹配，且金额非负。 */
    private void assertCouponParams(String couponType, Integer discountAmount, Integer discountRate,
                                    Integer minAmount, Integer maxDiscount) {
        if (!Coupon.TYPE_FULL_REDUCTION.equals(couponType)
                && !Coupon.TYPE_DISCOUNT.equals(couponType)
                && !Coupon.TYPE_CASH.equals(couponType)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "券类型只能为 FULL_REDUCTION / DISCOUNT / CASH");
        }
        if (minAmount != null && minAmount < 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "使用门槛金额不能为负");
        }
        if (Coupon.TYPE_DISCOUNT.equals(couponType)) {
            if (discountRate == null || discountRate <= 0 || discountRate >= 100) {
                throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                        "折扣券折扣率须在 1 ~ 99 之间（85 表示 8.5 折）");
            }
            if (maxDiscount != null && maxDiscount < 0) {
                throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "最高优惠金额不能为负");
            }
        } else {
            if (discountAmount == null || discountAmount <= 0) {
                throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "优惠金额必须大于 0");
            }
        }
    }

    /** 发放时把券的优惠额度落成快照（折扣券落「最高优惠」，满减/现金券落「优惠金额」）。 */
    private Integer resolveGrantAmount(Coupon coupon) {
        if (Coupon.TYPE_DISCOUNT.equals(coupon.getCouponType())) {
            return coupon.getMaxDiscount();
        }
        return coupon.getDiscountAmount();
    }

    /** 生成一批互不相同、且尽量不与库内冲突的码值。 */
    private List<String> newCodeList(int count) {
        List<String> codes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int j = 0; j < CODE_LENGTH; j++) {
                sb.append(CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)]);
            }
            String candidate = sb.toString();
            Long exists = redeemCodeMapper.selectCount(
                    new LambdaQueryWrapper<RedeemCode>().eq(RedeemCode::getCode, candidate));
            if (exists != null && exists > 0) {
                i--; // 极小概率碰撞，重抽
                continue;
            }
            codes.add(candidate);
        }
        return codes;
    }

    /** 随机后缀（大写字母 + 数字），用于批次号。 */
    private String randomSuffix(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** 聚合行 → 批次视图；MySQL 的 SUM/COUNT 可能返回 Long / BigDecimal，统一按 Number 取值。 */
    private RedeemCodeBatch toBatch(Map<String, Object> row) {
        RedeemCodeBatch batch = new RedeemCodeBatch();
        batch.setBatchNo(str(row.get("batch_no")));
        batch.setBatchName(str(row.get("batch_name")));
        batch.setCouponId(longValue(row.get("coupon_id")));
        batch.setCouponName(str(row.get("coupon_name")));
        batch.setTotalCount(longValue(row.get("total_count")));
        batch.setUsedCount(longValue(row.get("used_count")));
        batch.setUnusedCount(longValue(row.get("unused_count")));
        batch.setVoidedCount(longValue(row.get("voided_count")));
        Object createdAt = row.get("created_at");
        if (createdAt instanceof LocalDateTime time) {
            batch.setCreatedAt(time);
        }
        Object validStart = row.get("valid_start_time");
        if (validStart instanceof LocalDateTime time) {
            batch.setValidStartTime(time);
        }
        Object validEnd = row.get("valid_end_time");
        if (validEnd instanceof LocalDateTime time) {
            batch.setValidEndTime(time);
        }
        return batch;
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(String.valueOf(value));
    }
}
