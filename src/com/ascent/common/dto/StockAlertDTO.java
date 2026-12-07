package com.ascent.common.dto;

import java.io.Serializable;

/** 当前商品库存状态；level 为 NORMAL、LOW_STOCK 或 OUT_OF_STOCK。 */
public final class StockAlertDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final ProductDTO product;
    private final int threshold;
    private final String level;

    public StockAlertDTO(ProductDTO product, int threshold, String level) {
        this.product = product;
        this.threshold = threshold;
        this.level = level;
    }
    public ProductDTO getProduct() { return product; }
    public int getThreshold() { return threshold; }
    public String getLevel() { return level; }
}
