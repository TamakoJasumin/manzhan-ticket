/**
 * 优惠券、兑换码、转让 —— 领域包的 Mapper 接口所在包。
 *
 * <p>本包被两个入口应用共同扫描（C 端与管理端共享同一份领域实现）。
 *
 * <p>按业务域分包是为将来拆分微服务预留切割线（ARCHITECTURE.md §10）：
 * 届时的动作是「移包 + 加注解」，而非重写业务代码。
 *
 * <p><b>已实现</b>：CouponMapper / CouponGrantMapper / RedeemCodeMapper
 * （V11 迁移新建 coupon / coupon_grant / redeem_code 三张表，对应 MKT-01 ~ MKT-09）。
 */
package com.manzhan.domain.marketing.mapper;
