package com.ascent.common.dto;

import java.io.Serializable;

/** 私有评价记录，仅返回本人或管理员；订单号不进入公开展示模型。 */
public final class ReviewDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long id;
    private final long orderId;
    private final long productId;
    private final long userId;
    private final int rating;
    private final String content;
    private final String createdAt;
    private final String updatedAt;
    private final String adminReply;
    private final long replyBy;
    private final String repliedAt;

    public ReviewDTO(long id, long orderId, long productId, long userId, int rating, String content, String createdAt, String updatedAt, String adminReply, long replyBy, String repliedAt) {
        this.id = id;
        this.orderId = orderId;
        this.productId = productId;
        this.userId = userId;
        this.rating = rating;
        this.content = content;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.adminReply = adminReply;
        this.replyBy = replyBy;
        this.repliedAt = repliedAt;
    }
    public long getId() { return id; }
    public long getOrderId() { return orderId; }
    public long getProductId() { return productId; }
    public long getUserId() { return userId; }
    public int getRating() { return rating; }
    public String getContent() { return content; }
    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }
    public String getAdminReply() { return adminReply; }
    public long getReplyBy() { return replyBy; }
    public String getRepliedAt() { return repliedAt; }
}
