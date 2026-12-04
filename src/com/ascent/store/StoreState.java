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
    private Map<Long, FulfillmentDTO> fulfillments = new LinkedHashMap<>();
    private Map<Long, java.util.List<OrderEventDTO>> orderEvents = new LinkedHashMap<>();
    private Map<Long, ReviewDTO> reviews = new LinkedHashMap<>();
    private Map<Long, Integer> stockThresholds = new LinkedHashMap<>();
    private long reviewSequence;
    private long refundSequence;
    private long ticketSequence;

    /** 旧快照缺少新增字段，反序列化后补空集合，账号、商品、订单及主键保持原值。 */
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        if (carts == null) carts = new LinkedHashMap<>();
        if (refunds == null) refunds = new LinkedHashMap<>();
        if (tickets == null) tickets = new LinkedHashMap<>();
        if (fulfillments == null) fulfillments = new LinkedHashMap<>();
        if (orderEvents == null) orderEvents = new LinkedHashMap<>();
        if (reviews == null) reviews = new LinkedHashMap<>();
        if (stockThresholds == null) stockThresholds = new LinkedHashMap<>();
    }
    public Map<Long, Map<Long, Integer>> getCarts() { return carts; }
    public Map<Long, RefundDTO> getRefunds() { return refunds; }
    public Map<Long, TicketDTO> getTickets() { return tickets; }
    public long nextRefundId() { return refundSequence = Math.incrementExact(refundSequence); }
    public long nextTicketId() { return ticketSequence = Math.incrementExact(ticketSequence); }
    public Map<Long, FulfillmentDTO> getFulfillments() { return fulfillments; }
    public Map<Long, java.util.List<OrderEventDTO>> getOrderEvents() { return orderEvents; }
    public Map<Long, Integer> getStockThresholds() { return stockThresholds; }
    public Map<Long, ReviewDTO> getReviews() { return reviews; }
    public long nextReviewId() { return reviewSequence = Math.incrementExact(reviewSequence); }

    /** 状态与事件统一写入当前事务快照；调用者负责鉴权与状态前置条件。 */
    public void recordOrder(OrderDTO next, long actorId, String note) {
        OrderDTO previous = orders.put(next.getId(), next);
        String time = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        orderEvents.computeIfAbsent(next.getId(), ignored -> new java.util.ArrayList<>()).add(
                new OrderEventDTO(previous == null ? null : previous.getStatus(), next.getStatus(), actorId, time, note));
    }
    public OrderDetailDTO orderDetail(long id) {
        return new OrderDetailDTO(orders.get(id), fulfillments.get(id), orderEvents.getOrDefault(id, java.util.Collections.emptyList()));
    }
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
        validatePriorityData();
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
                    && validText(r.getReason(), 500) && r.getCreatedAt() != null && fulfillable(r.getPreviousOrderStatus()), "售后数据无效");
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
            require(fulfillable(o.getStatus()) || "REFUND_PENDING".equals(o.getStatus()) || "REFUNDED".equals(o.getStatus()), "订单状态无效");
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
    private static boolean fulfillable(String status) {
        return "CREATED".equals(status) || "SHIPPED".equals(status) || "COMPLETED".equals(status);
    }
    /** 核对发货状态、评价购买凭据和事件链，防止保存互相矛盾的快照。 */
    private void validatePriorityData() throws IOException {
        require(fulfillments != null && orderEvents != null && reviews != null && stockThresholds != null, "新业务集合无效");
        for (Map.Entry<Long, Integer> e : stockThresholds.entrySet())
            require(products.containsKey(e.getKey()) && e.getValue() != null && e.getValue() >= 0, "库存阈值无效");
        Map<Long, String> baseStatuses = new LinkedHashMap<>();
        for (RefundDTO r : refunds.values()) if ("PENDING".equals(r.getStatus()) || "APPROVED".equals(r.getStatus()))
            baseStatuses.put(r.getOrderId(), r.getPreviousOrderStatus());
        for (Map.Entry<Long, FulfillmentDTO> e : fulfillments.entrySet()) {
            FulfillmentDTO f = e.getValue();
            require(f != null && e.getKey() != null && e.getKey() == f.getOrderId() && orders.containsKey(e.getKey())
                    && validText(f.getCarrier(), 40) && validText(f.getTrackingNumber(), 80) && f.getShippedAt() != null, "发货记录无效");
        }
        for (OrderDTO o : orders.values()) {
            String status = ("REFUND_PENDING".equals(o.getStatus()) || "REFUNDED".equals(o.getStatus()))
                    ? baseStatuses.get(o.getId()) : o.getStatus();
            FulfillmentDTO f = fulfillments.get(o.getId());
            require("CREATED".equals(status) ? f == null : f != null, "订单与运单不一致");
            if (f != null) require("COMPLETED".equals(status) ? f.getReceivedAt() != null : f.getReceivedAt() == null, "收货状态不一致");
        }
        for (Map.Entry<Long, java.util.List<OrderEventDTO>> e : orderEvents.entrySet()) {
            require(orders.containsKey(e.getKey()) && e.getValue() != null && !e.getValue().isEmpty(), "订单历史引用无效");
            String previous = null;
            boolean first = true;
            for (OrderEventDTO event : e.getValue()) {
                require(event != null && users.containsKey(event.getActorId()) && event.getCreatedAt() != null
                        && validText(event.getNote(), 300) && validStatus(event.getToStatus())
                        && (event.getFromStatus() == null || validStatus(event.getFromStatus()))
                        && (first || java.util.Objects.equals(previous, event.getFromStatus())), "订单历史链无效");
                first = false; previous = event.getToStatus();
            }
            require(orders.get(e.getKey()).getStatus().equals(previous), "订单历史与当前状态不一致");
        }
        Set<String> reviewedItems = new HashSet<>();
        for (Map.Entry<Long, ReviewDTO> e : reviews.entrySet()) {
            ReviewDTO r = e.getValue();
            require(r != null && e.getKey() != null && e.getKey() > 0 && e.getKey() == r.getId(), "评价主键无效");
            OrderDTO o = orders.get(r.getOrderId());
            FulfillmentDTO f = fulfillments.get(r.getOrderId());
            require(o != null && o.getUserId() == r.getUserId() && f != null && f.getReceivedAt() != null
                    && o.getItems().stream().anyMatch(i -> i.getProductId() == r.getProductId())
                    && reviewedItems.add(r.getOrderId() + ":" + r.getProductId()) && r.getRating() >= 1 && r.getRating() <= 5
                    && validText(r.getContent(), 500) && r.getCreatedAt() != null && r.getUpdatedAt() != null, "评价凭据或内容无效");
            require(r.getAdminReply() == null ? r.getReplyBy() == 0 && r.getRepliedAt() == null
                    : validText(r.getAdminReply(), 500) && users.containsKey(r.getReplyBy())
                    && users.get(r.getReplyBy()).getRole() == Role.ADMIN && r.getRepliedAt() != null, "评价回复无效");
            reviewSequence = Math.max(reviewSequence, r.getId());
        }
    }
    private static boolean validStatus(String value) {
        return fulfillable(value) || "REFUND_PENDING".equals(value) || "REFUNDED".equals(value);
    }
    private static boolean validText(String text, int max) { return text != null && !text.trim().isEmpty() && text.length() <= max; }
    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
