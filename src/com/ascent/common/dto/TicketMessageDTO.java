package com.ascent.common.dto;

import java.io.Serializable;

/** 客服消息快照；admin 标识服务端验证过的客服身份。 */
public final class TicketMessageDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long authorId;
    private final boolean admin;
    private final String message;
    private final String createdAt;

    public TicketMessageDTO(long authorId, boolean admin, String message, String createdAt) {
        this.authorId = authorId;
        this.admin = admin;
        this.message = message;
        this.createdAt = createdAt;
    }
    public long getAuthorId() { return authorId; }
    public boolean isAdmin() { return admin; }
    public String getMessage() { return message; }
    public String getCreatedAt() { return createdAt; }
}
