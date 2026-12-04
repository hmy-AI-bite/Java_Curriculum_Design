package com.ascent.common.dto;

import java.io.Serializable;

/** 商品销量及退款冲减；金额取订单快照，非当前商品价格。 */
public final class ProductSalesDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long productId;
    private final String productName;
    private final long orderedQuantity;
    private final long orderAmountCents;
    private final long refundedQuantity;
    private final long refundAmountCents;
    private final long netQuantity;
    private final long netAmountCents;

    public ProductSalesDTO(long productId, String productName, long orderedQuantity, long orderAmountCents, long refundedQuantity, long refundAmountCents, long netQuantity, long netAmountCents) {
        this.productId = productId;
        this.productName = productName;
        this.orderedQuantity = orderedQuantity;
        this.orderAmountCents = orderAmountCents;
        this.refundedQuantity = refundedQuantity;
        this.refundAmountCents = refundAmountCents;
        this.netQuantity = netQuantity;
        this.netAmountCents = netAmountCents;
    }
    public long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public long getOrderedQuantity() { return orderedQuantity; }
    public long getOrderAmountCents() { return orderAmountCents; }
    public long getRefundedQuantity() { return refundedQuantity; }
    public long getRefundAmountCents() { return refundAmountCents; }
    public long getNetQuantity() { return netQuantity; }
    public long getNetAmountCents() { return netAmountCents; }
}
