package com.ascent.common.dto;

import java.io.Serializable;
import java.util.*;

/** 本人或管理员订单详情；包含发货信息和状态历史。 */
public final class OrderDetailDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final OrderDTO order;
    private final FulfillmentDTO fulfillment;
    private final List<OrderEventDTO> events;

    public OrderDetailDTO(OrderDTO order, FulfillmentDTO fulfillment, List<OrderEventDTO> events) {
        this.order = order;
        this.fulfillment = fulfillment;
        this.events = Collections.unmodifiableList(new ArrayList<>(events));
    }
    public OrderDTO getOrder() { return order; }
    public FulfillmentDTO getFulfillment() { return fulfillment; }
    public List<OrderEventDTO> getEvents() { return events; }
}
