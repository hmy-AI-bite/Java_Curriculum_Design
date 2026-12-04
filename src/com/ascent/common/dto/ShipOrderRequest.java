package com.ascent.common.dto;

import java.io.Serializable;

/** 管理员发货请求；仅记录课程演示承运方和运单号。 */
public final class ShipOrderRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long orderId;
    private final String carrier;
    private final String trackingNumber;

    public ShipOrderRequest(long orderId, String carrier, String trackingNumber) {
        this.orderId = orderId;
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
    }
    public long getOrderId() { return orderId; }
    public String getCarrier() { return carrier; }
    public String getTrackingNumber() { return trackingNumber; }
}
