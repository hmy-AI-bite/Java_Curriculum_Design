package com.ascent.common.dto;

import java.io.Serializable;

/** 公开评价展示；不暴露用户 ID、订单 ID 或完整登录名。 */
public final class ProductReviewDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long id;
    private final long productId;
    private final String authorName;
    private final int rating;
    private final String content;
    private final String adminReply;
    private final String createdAt;
    private final String updatedAt;
    private final String repliedAt;
    private final boolean refunded;

    public ProductReviewDTO(long id, long productId, String authorName, int rating, String content, String adminReply, String createdAt, String updatedAt, String repliedAt, boolean refunded) {
        this.id = id;
        this.productId = productId;
        this.authorName = authorName;
        this.rating = rating;
        this.content = content;
        this.adminReply = adminReply;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.repliedAt = repliedAt;
        this.refunded = refunded;
    }
    public long getId() { return id; }
    public long getProductId() { return productId; }
    public String getAuthorName() { return authorName; }
    public int getRating() { return rating; }
    public String getContent() { return content; }
    public String getAdminReply() { return adminReply; }
    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }
    public String getRepliedAt() { return repliedAt; }
    public boolean isRefunded() { return refunded; }
}
