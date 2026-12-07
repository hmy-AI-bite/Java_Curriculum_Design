package com.ascent.common.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 客服工单及完整对话；OPEN 可回复，CLOSED 只读。 */
public final class TicketDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long id;
    private final long userId;
    private final long orderId;
    private final String title;
    private final String status;
    private final String createdAt;
    private final List<TicketMessageDTO> messages;

    public TicketDTO(long id, long userId, long orderId, String title, String status, String createdAt, List<TicketMessageDTO> messages) {
        this.id = id;
        this.userId = userId;
        this.orderId = orderId;
        this.title = title;
        this.status = status;
        this.createdAt = createdAt;
        this.messages = Collections.unmodifiableList(new ArrayList<>(messages));
    }
    public long getId() { return id; }
    public long getUserId() { return userId; }
    public long getOrderId() { return orderId; }
    public String getTitle() { return title; }
    public String getStatus() { return status; }
    public String getCreatedAt() { return createdAt; }
    public List<TicketMessageDTO> getMessages() { return messages; }
}
