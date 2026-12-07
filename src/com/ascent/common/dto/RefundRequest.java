package com.ascent.common.dto;

import java.io.Serializable;

/** 整单退款申请；金额与用户身份由服务端确定。 */
public final class RefundRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long orderId;
    private final String reason;

    public RefundRequest(long orderId, String reason) {
        this.orderId = orderId;
        this.reason = reason;
    }
    public long getOrderId() { return orderId; }
    public String getReason() { return reason; }
}
