package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.Role;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import java.util.*;
import java.util.stream.Collectors;

/** 客服工单：用户与管理员异步对话，可关联本人订单，关闭后只读。 */
public final class SupportService extends FileBusinessService {
    public SupportService(FileStore store) { super(store); }
    public TicketDTO open(long userId, OpenTicketRequest request) throws AppException {
        if (request == null || request.getOrderId() < 0) throw invalid("关联订单 ID 无效");
        String title = text(request.getTitle(), 80, "工单标题");
        String message = text(request.getMessage(), 1000, "消息");
        return run(true, s -> {
            boolean isAdmin = actor(s, userId).getRole() == Role.ADMIN;
            if (request.getOrderId() != 0) {
                OrderDTO order = s.getOrders().get(request.getOrderId());
                if (order == null || order.getUserId() != userId) throw missing("本人订单");
            }
            String time = now();
            TicketDTO ticket = new TicketDTO(s.nextTicketId(), userId, request.getOrderId(), title, "OPEN", time,
                    Collections.singletonList(new TicketMessageDTO(userId, isAdmin, message, time)));
            s.getTickets().put(ticket.getId(), ticket);
            return ticket;
        });
    }
    public List<TicketDTO> list(long userId, boolean all) throws AppException {
        return run(false, s -> {
            if (all) admin(s, userId); else actor(s, userId);
            return s.getTickets().values().stream().filter(t -> all || t.getUserId() == userId)
                    .sorted(Comparator.comparingLong(TicketDTO::getId).reversed()).collect(Collectors.toList());
        });
    }
    public TicketDTO reply(long userId, TicketReplyRequest request) throws AppException {
        if (request == null || request.getTicketId() <= 0) throw invalid("工单 ID 无效");
        String message = text(request.getMessage(), 1000, "消息");
        return run(true, s -> {
            boolean isAdmin = actor(s, userId).getRole() == Role.ADMIN;
            TicketDTO ticket = s.getTickets().get(request.getTicketId());
            if (ticket == null || (!isAdmin && ticket.getUserId() != userId)) throw missing("工单");
            if (!"OPEN".equals(ticket.getStatus())) throw invalid("工单已关闭");
            List<TicketMessageDTO> messages = new ArrayList<>(ticket.getMessages());
            messages.add(new TicketMessageDTO(userId, isAdmin, message, now()));
            TicketDTO updated = new TicketDTO(ticket.getId(), ticket.getUserId(), ticket.getOrderId(), ticket.getTitle(),
                    ticket.getStatus(), ticket.getCreatedAt(), messages);
            s.getTickets().put(updated.getId(), updated);
            return updated;
        });
    }
    public TicketDTO close(long userId, long ticketId) throws AppException {
        return run(true, s -> {
            boolean isAdmin = actor(s, userId).getRole() == Role.ADMIN;
            TicketDTO ticket = s.getTickets().get(ticketId);
            if (ticket == null || (!isAdmin && ticket.getUserId() != userId)) throw missing("工单");
            TicketDTO closed = new TicketDTO(ticket.getId(), ticket.getUserId(), ticket.getOrderId(), ticket.getTitle(),
                    "CLOSED", ticket.getCreatedAt(), ticket.getMessages());
            s.getTickets().put(closed.getId(), closed);
            return closed;
        });
    }
}
