package com.ascent.common.dto;

import java.io.Serializable;

/** 创建客服工单；orderId=0 表示不关联订单。 */
public final class OpenTicketRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long orderId;
    private final String title;
    private final String message;

    public OpenTicketRequest(long orderId, String title, String message) {
        this.orderId = orderId;
        this.title = title;
        this.message = message;
    }
    public long getOrderId() { return orderId; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
}
