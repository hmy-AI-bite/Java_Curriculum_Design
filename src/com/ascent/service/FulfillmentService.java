package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import java.util.*;
import java.util.stream.Collectors;

/** 发货、确认收货与订单历史；状态、运单和事件在同一文件事务中提交。 */
public final class FulfillmentService extends FileBusinessService {
    public FulfillmentService(FileStore store) { super(store); }
    public List<OrderDTO> listAll(long adminId) throws AppException {
        return run(false, s -> {
            admin(s, adminId);
            return s.getOrders().values().stream().sorted(Comparator.comparingLong(OrderDTO::getId).reversed())
                    .collect(Collectors.toList());
        });
    }
    public OrderDetailDTO detail(long userId, long orderId) throws AppException {
        if (orderId <= 0) throw invalid("订单 ID 无效");
        return run(false, s -> {
            boolean isAdmin = actor(s, userId).getRole() == com.ascent.common.Role.ADMIN;
            OrderDTO order = s.getOrders().get(orderId);
            if (order == null || (!isAdmin && order.getUserId() != userId)) throw missing("订单");
            return s.orderDetail(orderId);
        });
    }
    public OrderDetailDTO ship(long adminId, ShipOrderRequest request) throws AppException {
        if (request == null || request.getOrderId() <= 0) throw invalid("订单 ID 无效");
        String carrier = text(request.getCarrier(), 40, "承运方");
        String tracking = text(request.getTrackingNumber(), 80, "运单号");
        return run(true, s -> {
            admin(s, adminId);
            OrderDTO order = s.getOrders().get(request.getOrderId());
            if (order == null) throw missing("订单");
            if (!"CREATED".equals(order.getStatus())) throw invalid("仅已创建且未处于售后的订单可以发货");
            s.getFulfillments().put(order.getId(), new FulfillmentDTO(order.getId(), carrier, tracking, now(), null));
            s.recordOrder(new OrderDTO(order.getId(), order.getUserId(), order.getTotalCents(), "SHIPPED",
                    order.getCreatedAt(), order.getItems()), adminId, "管理员发货");
            return s.orderDetail(order.getId());
        });
    }
    public OrderDetailDTO receive(long userId, long orderId) throws AppException {
        if (orderId <= 0) throw invalid("订单 ID 无效");
        return run(true, s -> {
            actor(s, userId);
            OrderDTO order = s.getOrders().get(orderId);
            if (order == null || order.getUserId() != userId) throw missing("本人订单");
            if (!"SHIPPED".equals(order.getStatus())) throw invalid("仅已发货且未处于售后的订单可以确认收货");
            FulfillmentDTO shipment = s.getFulfillments().get(orderId);
            s.getFulfillments().put(orderId, new FulfillmentDTO(orderId, shipment.getCarrier(), shipment.getTrackingNumber(),
                    shipment.getShippedAt(), now()));
            s.recordOrder(new OrderDTO(order.getId(), userId, order.getTotalCents(), "COMPLETED", order.getCreatedAt(), order.getItems()),
                    userId, "用户确认收货");
            return s.orderDetail(orderId);
        });
    }
}
