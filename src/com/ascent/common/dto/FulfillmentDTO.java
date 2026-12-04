package com.ascent.common.dto;

import java.io.Serializable;

/** 订单发货与收货快照；未确认收货时 receivedAt 为 null。 */
public final class FulfillmentDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long orderId;
    private final String carrier;
    private final String trackingNumber;
    private final String shippedAt;
    private final String receivedAt;

    public FulfillmentDTO(long orderId, String carrier, String trackingNumber, String shippedAt, String receivedAt) {
        this.orderId = orderId;
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
        this.shippedAt = shippedAt;
        this.receivedAt = receivedAt;
    }
    public long getOrderId() { return orderId; }
    public String getCarrier() { return carrier; }
    public String getTrackingNumber() { return trackingNumber; }
    public String getShippedAt() { return shippedAt; }
    public String getReceivedAt() { return receivedAt; }
}
