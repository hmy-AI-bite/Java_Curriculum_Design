package com.ascent.common.dto;

import java.io.Serializable;

/** 售后退款记录；PENDING、APPROVED、REJECTED 三种状态。 */
public final class RefundDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long id;
    private final long orderId;
    private final long userId;
    private final long amountCents;
    private final String reason;
    private final String status;
    private final String reviewNote;
    private final String createdAt;
    private final String reviewedAt;
    private final String previousOrderStatus;

    public String getPreviousOrderStatus() { return previousOrderStatus == null ? "CREATED" : previousOrderStatus; }

    public RefundDTO(long id, long orderId, long userId, long amountCents, String reason, String status, String reviewNote, String createdAt, String reviewedAt) {
        this(id, orderId, userId, amountCents, reason, status, reviewNote, createdAt, reviewedAt, "CREATED");
    }

    public RefundDTO(long id, long orderId, long userId, long amountCents, String reason, String status, String reviewNote, String createdAt, String reviewedAt, String previousOrderStatus) {
        this.previousOrderStatus = previousOrderStatus;
        this.id = id;
        this.orderId = orderId;
        this.userId = userId;
        this.amountCents = amountCents;
        this.reason = reason;
        this.status = status;
        this.reviewNote = reviewNote;
        this.createdAt = createdAt;
        this.reviewedAt = reviewedAt;
    }
    public long getId() { return id; }
    public long getOrderId() { return orderId; }
    public long getUserId() { return userId; }
    public long getAmountCents() { return amountCents; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public String getReviewNote() { return reviewNote; }
    public String getCreatedAt() { return createdAt; }
    public String getReviewedAt() { return reviewedAt; }
}
