package com.manzhan.domain.event.model;

/**
 * 库存对账结果（{@link com.manzhan.domain.event.service.StockService#reconcile} 返回值）。
 *
 * <p>对账是<b>以 DB 为唯一真相源</b>的单向修正：Redis 偏离时直接覆盖为 DB 值，
 * 因此本记录表达的是「修正前观察到的差异」，而非修正后的状态。
 *
 * @param ticketTypeId    票种 id
 * @param ticketTypeName  票种名快照
 * @param redisAvailable  修正前 Redis 可售余量；{@code -1} 表示键未初始化（视为一致，下一次访问会重建）
 * @param dbAvailable     DB {@code available_stock} 列值（真相源）
 * @param derivedAvailable 由 {@code total - sold - locked} 推导出的可售余量；
 *                         与 {@code dbAvailable} 不一致说明 DB 三列自身已不自洽，需人工介入
 * @param diff            差异量（{@code redisAvailable - dbAvailable}，正数 = Redis 多卖）
 * @param consistent      是否一致（{@code |diff| <= 0}）
 */
public record StockReconcileResult(
        Long ticketTypeId,
        String ticketTypeName,
        int redisAvailable,
        int dbAvailable,
        int derivedAvailable,
        int diff,
        boolean consistent) {

    /** 是否需要人工介入（DB 三列不自洽 —— 比 Redis 漂移严重得多）。 */
    public boolean dbInconsistent() {
        return derivedAvailable != dbAvailable;
    }
}