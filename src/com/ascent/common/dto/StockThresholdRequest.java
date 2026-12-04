package com.ascent.common.dto;

import java.io.Serializable;

/** 商品预警阈值设置；不修改商品实际库存。 */
public final class StockThresholdRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long productId;
    private final int threshold;

    public StockThresholdRequest(long productId, int threshold) {
        this.productId = productId;
        this.threshold = threshold;
    }
    public long getProductId() { return productId; }
    public int getThreshold() { return threshold; }
}
