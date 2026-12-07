package com.ascent.common.dto;

import java.io.Serializable;

/**
 * 订单明细行（W2）。
 *
 * <p>提示：客户端只传 productId 和 quantity；
 * 单价、总价必须由服务端根据服务端文件中的价格重新计算。</p>
 */
public final class OrderItemDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private final long productId;
    private final int quantity;
    private final String productName;
    private final long unitPriceCents;

    public OrderItemDTO(long productId, int quantity) {
        this(productId, quantity, null, 0);
    }

    /** 响应用的下单快照；请求中的名称和价格仍不采信。 */
    public OrderItemDTO(long productId, int quantity, String productName, long unitPriceCents) {
        this.productId = productId;
        this.quantity = quantity;
        this.productName = productName;
        this.unitPriceCents = unitPriceCents;
    }

    public long getProductId() {
        return productId;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getProductName() {
        return productName;
    }

    public long getUnitPriceCents() {
        return unitPriceCents;
    }

    @Override
    public String toString() {
        return "OrderItemDTO{productId=" + productId + ", quantity=" + quantity + '}';
    }
}
