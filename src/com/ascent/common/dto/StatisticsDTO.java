package com.ascent.common.dto;

import java.io.Serializable;
import java.util.*;

/** 课程订单记账统计，非支付结算报表；库存和账号数量为当前全局值。 */
public final class StatisticsDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String fromDate;
    private final String toDate;
    private final long orderCount;
    private final long orderAmountCents;
    private final long refundedOrderCount;
    private final long refundAmountCents;
    private final long netOrderAmountCents;
    private final long orderedQuantity;
    private final long netQuantity;
    private final long userCount;
    private final long productCount;
    private final long lowStockCount;
    private final Map<String, Long> statusCounts;
    private final List<ProductSalesDTO> topProducts;

    public StatisticsDTO(String fromDate, String toDate, long orderCount, long orderAmountCents, long refundedOrderCount, long refundAmountCents, long netOrderAmountCents, long orderedQuantity, long netQuantity, long userCount, long productCount, long lowStockCount, Map<String, Long> statusCounts, List<ProductSalesDTO> topProducts) {
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.orderCount = orderCount;
        this.orderAmountCents = orderAmountCents;
        this.refundedOrderCount = refundedOrderCount;
        this.refundAmountCents = refundAmountCents;
        this.netOrderAmountCents = netOrderAmountCents;
        this.orderedQuantity = orderedQuantity;
        this.netQuantity = netQuantity;
        this.userCount = userCount;
        this.productCount = productCount;
        this.lowStockCount = lowStockCount;
        this.statusCounts = Collections.unmodifiableMap(new LinkedHashMap<>(statusCounts));
        this.topProducts = Collections.unmodifiableList(new ArrayList<>(topProducts));
    }
    public String getFromDate() { return fromDate; }
    public String getToDate() { return toDate; }
    public long getOrderCount() { return orderCount; }
    public long getOrderAmountCents() { return orderAmountCents; }
    public long getRefundedOrderCount() { return refundedOrderCount; }
    public long getRefundAmountCents() { return refundAmountCents; }
    public long getNetOrderAmountCents() { return netOrderAmountCents; }
    public long getOrderedQuantity() { return orderedQuantity; }
    public long getNetQuantity() { return netQuantity; }
    public long getUserCount() { return userCount; }
    public long getProductCount() { return productCount; }
    public long getLowStockCount() { return lowStockCount; }
    public Map<String, Long> getStatusCounts() { return statusCounts; }
    public List<ProductSalesDTO> getTopProducts() { return topProducts; }
}
