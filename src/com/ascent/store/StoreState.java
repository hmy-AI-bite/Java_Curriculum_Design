package com.ascent.store;

import com.ascent.common.dto.*;
import com.ascent.dao.UserRecord;
import java.io.IOException;
import java.io.Serializable;
import java.io.ObjectInputStream;
import com.ascent.common.Role;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** 完整文件快照；账号、商品、订单、购物车、退款与工单一起保存，避免只写成功一半。 */
public final class StoreState implements Serializable {
    private static final long serialVersionUID = 1L;
    private final int version = 1;
    private final Map<Long, UserRecord> users = new LinkedHashMap<>();
    private final Map<Long, ProductDTO> products = new LinkedHashMap<>();
    private final Map<Long, OrderDTO> orders = new LinkedHashMap<>();
    private Map<Long, Map<Long, Integer>> carts = new LinkedHashMap<>();
    private Map<Long, RefundDTO> refunds = new LinkedHashMap<>();
    private Map<Long, TicketDTO> tickets = new LinkedHashMap<>();
    private long refundSequence;
    private long ticketSequence;

    /** 旧快照缺少新增字段，反序列化后补空集合，账号、商品、订单及主键保持原值。 */
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        if (carts == null) carts = new LinkedHashMap<>();
        if (refunds == null) refunds = new LinkedHashMap<>();
        if (tickets == null) tickets = new LinkedHashMap<>();
    }
    public Map<Long, Map<Long, Integer>> getCarts() { return carts; }
    public Map<Long, RefundDTO> getRefunds() { return refunds; }
    public Map<Long, TicketDTO> getTickets() { return tickets; }
    public long nextRefundId() { return refundSequence = Math.incrementExact(refundSequence); }
    public long nextTicketId() { return ticketSequence = Math.incrementExact(ticketSequence); }
    private long userSequence;
    private long productSequence;
    private long orderSequence;
    private boolean legacyImported;
    public boolean isLegacyImported() { return legacyImported; }
    public void markLegacyImported() { legacyImported = true; }
    public Map<Long, UserRecord> getUsers() { return users; }
    public Map<Long, ProductDTO> getProducts() { return products; }
    public Map<Long, OrderDTO> getOrders() { return orders; }
    public long nextUserId() { return userSequence = Math.incrementExact(userSequence); }
    public long nextProductId() { return productSequence = Math.incrementExact(productSequence); }
    public long nextOrderId() { return orderSequence = Math.incrementExact(orderSequence); }

    /** 校验引用、金额与主键，损坏文件必须报错，不能静默清空数据。 */
    public void validate() throws IOException {
        require(version == 1 && users != null && products != null && orders != null, "文件格式版本无效");
        Set<String> names = new HashSet<>();
        for (Map.Entry<Long, UserRecord> e : users.entrySet()) {
            UserRecord u = e.getValue();
            require(u != null && e.getKey() != null && e.getKey() > 0 && e.getKey() == u.getId(), "用户主键无效");
            require(u.getUsername() != null && !u.getUsername().isEmpty() && names.add(u.getUsername())
                    && u.getRole() != null && u.getPasswordHash() != null && !u.getPasswordHash().isEmpty()
                    && u.getSalt() != null && !u.getSalt().isEmpty(), "用户数据无效");
            userSequence = Math.max(userSequence, u.getId());
        }
        for (Map.Entry<Long, ProductDTO> e : products.entrySet()) {
            ProductDTO p = e.getValue();
            require(p != null && e.getKey() != null && e.getKey() > 0 && e.getKey() == p.getId(), "商品主键无效");
            require(p.getName() != null && !p.getName().trim().isEmpty() && p.getPriceCents() >= 0 && p.getStock() >= 0, "商品数据无效");
            productSequence = Math.max(productSequence, p.getId());
        }
        for (Map.Entry<Long, OrderDTO> e : orders.entrySet()) {
            OrderDTO o = e.getValue();
            require(o != null && e.getKey() != null && e.getKey() > 0 && e.getKey() == o.getId(), "订单主键无效");
            require(users.containsKey(o.getUserId()) && o.getCreatedAt() != null && o.getStatus() != null
                    && o.getItems() != null && !o.getItems().isEmpty() && o.getTotalCents() >= 0, "订单数据无效");
            long total = 0;
            try {
                for (OrderItemDTO item : o.getItems()) {
                    require(item != null && products.containsKey(item.getProductId()) && item.getQuantity() > 0
                            && item.getProductName() != null && item.getUnitPriceCents() >= 0, "订单明细无效");
                    total = Math.addExact(total, Math.multiplyExact(item.getUnitPriceCents(), (long) item.getQuantity()));
                }
            } catch (ArithmeticException ex) { throw new IOException("订单金额超出范围", ex); }
            require(total == o.getTotalCents(), "订单总额与明细不一致");
            orderSequence = Math.max(orderSequence, o.getId());
        }
        validateCustomerData();
    }
    /** 跨模块引用与状态一致性校验；购物车允许保留已下架商品，以便用户移除。 */
    private void validateCustomerData() throws IOException {
        require(carts != null && refunds != null && tickets != null, "业务集合无效");
        for (Map.Entry<Long, Map<Long, Integer>> e : carts.entrySet()) {
            require(users.containsKey(e.getKey()) && e.getValue() != null, "购物车用户无效");
            for (Map.Entry<Long, Integer> line : e.getValue().entrySet())
                require(line.getKey() != null && line.getKey() > 0 && line.getValue() != null && line.getValue() > 0, "购物车明细无效");
        }
        Set<Long> pending = new HashSet<>();
        Set<Long> approved = new HashSet<>();
        for (Map.Entry<Long, RefundDTO> e : refunds.entrySet()) {
            RefundDTO r = e.getValue();
            require(r != null && e.getKey() != null && e.getKey() > 0 && e.getKey() == r.getId(), "售后主键无效");
            OrderDTO o = orders.get(r.getOrderId());
            require(o != null && o.getUserId() == r.getUserId() && o.getTotalCents() == r.getAmountCents()
                    && validText(r.getReason(), 500) && r.getCreatedAt() != null, "售后数据无效");
            if ("PENDING".equals(r.getStatus())) {
                require(pending.add(o.getId()) && "REFUND_PENDING".equals(o.getStatus())
                        && r.getReviewedAt() == null && r.getReviewNote() == null, "待审核售后状态无效");
            } else {
                require(("APPROVED".equals(r.getStatus()) || "REJECTED".equals(r.getStatus()))
                        && validText(r.getReviewNote(), 500) && r.getReviewedAt() != null, "售后审核记录无效");
                if ("APPROVED".equals(r.getStatus()))
                    require(approved.add(o.getId()) && "REFUNDED".equals(o.getStatus()), "退款状态无效");
            }
            refundSequence = Math.max(refundSequence, r.getId());
        }
        for (OrderDTO o : orders.values()) {
            require("CREATED".equals(o.getStatus()) || "REFUND_PENDING".equals(o.getStatus()) || "REFUNDED".equals(o.getStatus()), "订单状态无效");
            require(!"REFUND_PENDING".equals(o.getStatus()) || pending.contains(o.getId()), "缺少待审核记录");
            require(!"REFUNDED".equals(o.getStatus()) || approved.contains(o.getId()), "缺少退款记录");
        }
        for (Map.Entry<Long, TicketDTO> e : tickets.entrySet()) {
            TicketDTO t = e.getValue();
            require(t != null && e.getKey() != null && e.getKey() > 0 && e.getKey() == t.getId(), "工单主键无效");
            OrderDTO order = orders.get(t.getOrderId());
            require(users.containsKey(t.getUserId()) && validText(t.getTitle(), 80) && t.getCreatedAt() != null
                    && ("OPEN".equals(t.getStatus()) || "CLOSED".equals(t.getStatus()))
                    && (t.getOrderId() == 0 || (order != null && order.getUserId() == t.getUserId()))
                    && t.getMessages() != null && !t.getMessages().isEmpty(), "工单数据无效");
            for (TicketMessageDTO m : t.getMessages()) {
                require(m != null && users.containsKey(m.getAuthorId()) && validText(m.getMessage(), 1000)
                        && m.getCreatedAt() != null && (m.isAdmin() ? users.get(m.getAuthorId()).getRole() == Role.ADMIN
                        : m.getAuthorId() == t.getUserId()), "工单消息无效");
            }
            ticketSequence = Math.max(ticketSequence, t.getId());
        }
    }
    private static boolean validText(String text, int max) { return text != null && !text.trim().isEmpty() && text.length() <= max; }
    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
