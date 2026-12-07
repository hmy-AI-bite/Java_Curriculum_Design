package com.ascent.common.dto;

import java.io.Serializable;

/** 管理员评价回复；不允许修改用户评分及内容。 */
public final class ReviewReplyRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long reviewId;
    private final String reply;

    public ReviewReplyRequest(long reviewId, String reply) {
        this.reviewId = reviewId;
        this.reply = reply;
    }
    public long getReviewId() { return reviewId; }
    public String getReply() { return reply; }
}
