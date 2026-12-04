package com.ascent.common.dto;

import java.io.Serializable;

/** 按订单商品提交或修改评价；用户身份与购买资格由服务端核验。 */
public final class ReviewRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long orderId;
    private final long productId;
    private final int rating;
    private final String content;

    public ReviewRequest(long orderId, long productId, int rating, String content) {
        this.orderId = orderId;
        this.productId = productId;
        this.rating = rating;
        this.content = content;
    }
    public long getOrderId() { return orderId; }
    public long getProductId() { return productId; }
    public int getRating() { return rating; }
    public String getContent() { return content; }
}
