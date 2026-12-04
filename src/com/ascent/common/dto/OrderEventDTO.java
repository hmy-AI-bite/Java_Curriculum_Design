package com.ascent.common.dto;

import java.io.Serializable;

/** 订单状态记录；旧订单的首条事件可从原有状态开始。 */
public final class OrderEventDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String fromStatus;
    private final String toStatus;
    private final long actorId;
    private final String createdAt;
    private final String note;

    public OrderEventDTO(String fromStatus, String toStatus, long actorId, String createdAt, String note) {
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorId = actorId;
        this.createdAt = createdAt;
        this.note = note;
    }
    public String getFromStatus() { return fromStatus; }
    public String getToStatus() { return toStatus; }
    public long getActorId() { return actorId; }
    public String getCreatedAt() { return createdAt; }
    public String getNote() { return note; }
}
