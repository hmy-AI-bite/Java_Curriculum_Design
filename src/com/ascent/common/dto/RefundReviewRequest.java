package com.ascent.common.dto;

import java.io.Serializable;

/** 管理员退款审核；拒绝时也必须填写说明。 */
public final class RefundReviewRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long refundId;
    private final boolean approved;
    private final String note;

    public RefundReviewRequest(long refundId, boolean approved, String note) {
        this.refundId = refundId;
        this.approved = approved;
        this.note = note;
    }
    public long getRefundId() { return refundId; }
    public boolean isApproved() { return approved; }
    public String getNote() { return note; }
}
