package com.ascent.common.dto;

import java.io.Serializable;

/** 向客服工单追加消息；作者身份由服务端确定。 */
public final class TicketReplyRequest implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long ticketId;
    private final String message;

    public TicketReplyRequest(long ticketId, String message) {
        this.ticketId = ticketId;
        this.message = message;
    }
    public long getTicketId() { return ticketId; }
    public String getMessage() { return message; }
}
