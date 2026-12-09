package com.ascent.server;

import com.ascent.common.*;
import com.ascent.common.dto.*;
import com.ascent.service.*;
import com.ascent.shared.Protocol;

/** 将新增操作映射到同一组业务服务；既有两套协议保持原编号和数据格式。 */
public final class CustomerOperations {
    private final CartService carts;
    private final RefundService refunds;
    private final SupportService support;
    private final FulfillmentService fulfillment;
    private final ReviewService reviews;
    private final InventoryService inventory;
    private final StatisticsService statistics;
    public CustomerOperations(CartService carts, RefundService refunds, SupportService support, FulfillmentService fulfillment, ReviewService reviews, InventoryService inventory, StatisticsService statistics) {
        this.carts = carts; this.refunds = refunds; this.support = support;
        this.fulfillment = fulfillment; this.reviews = reviews;
        this.inventory = inventory; this.statistics = statistics;
    }
    public static int commonOp(int v2) {
        switch (v2) {
            case Protocol.OP_GET_CART: return OpCode.GET_CART;
            case Protocol.OP_SET_CART_ITEM: return OpCode.SET_CART_ITEM;
            case Protocol.OP_ADD_CART_ITEM: return OpCode.ADD_CART_ITEM;
            case Protocol.OP_CLEAR_CART: return OpCode.CLEAR_CART;
            case Protocol.OP_CHECKOUT_CART: return OpCode.CHECKOUT_CART;
            case Protocol.OP_APPLY_REFUND: return OpCode.APPLY_REFUND;
            case Protocol.OP_LIST_REFUNDS: return OpCode.LIST_REFUNDS;
            case Protocol.OP_ADMIN_LIST_REFUNDS: return OpCode.ADMIN_LIST_REFUNDS;
            case Protocol.OP_ADMIN_REVIEW_REFUND: return OpCode.ADMIN_REVIEW_REFUND;
            case Protocol.OP_OPEN_TICKET: return OpCode.OPEN_TICKET;
            case Protocol.OP_LIST_TICKETS: return OpCode.LIST_TICKETS;
            case Protocol.OP_REPLY_TICKET: return OpCode.REPLY_TICKET;
            case Protocol.OP_CLOSE_TICKET: return OpCode.CLOSE_TICKET;
            case Protocol.OP_ADMIN_LIST_TICKETS: return OpCode.ADMIN_LIST_TICKETS;
            case Protocol.OP_CONFIRM_RECEIPT: return OpCode.CONFIRM_RECEIPT;
            case Protocol.OP_GET_ORDER_DETAIL: return OpCode.GET_ORDER_DETAIL;
            case Protocol.OP_ADMIN_LIST_ORDERS: return OpCode.ADMIN_LIST_ORDERS;
            case Protocol.OP_ADMIN_SHIP_ORDER: return OpCode.ADMIN_SHIP_ORDER;
            case Protocol.OP_SAVE_REVIEW: return OpCode.SAVE_REVIEW;
            case Protocol.OP_GET_PRODUCT_REVIEWS: return OpCode.GET_PRODUCT_REVIEWS;
            case Protocol.OP_LIST_MY_REVIEWS: return OpCode.LIST_MY_REVIEWS;
            case Protocol.OP_ADMIN_REPLY_REVIEW: return OpCode.ADMIN_REPLY_REVIEW;
            case Protocol.OP_ADMIN_SET_STOCK_THRESHOLD: return OpCode.ADMIN_SET_STOCK_THRESHOLD;
            case Protocol.OP_ADMIN_LIST_STOCK_ALERTS: return OpCode.ADMIN_LIST_STOCK_ALERTS;
            case Protocol.OP_ADMIN_GET_STOCK_STATUS: return OpCode.ADMIN_GET_STOCK_STATUS;
            case Protocol.OP_ADMIN_GET_STATISTICS: return OpCode.ADMIN_GET_STATISTICS;
            default: return -1;
        }
    }
    public static boolean supports(int op) {
        switch (op) {
            case OpCode.GET_CART:
            case OpCode.SET_CART_ITEM:
            case OpCode.ADD_CART_ITEM:
            case OpCode.CLEAR_CART:
            case OpCode.CHECKOUT_CART:
            case OpCode.APPLY_REFUND:
            case OpCode.LIST_REFUNDS:
            case OpCode.ADMIN_LIST_REFUNDS:
            case OpCode.ADMIN_REVIEW_REFUND:
            case OpCode.OPEN_TICKET:
            case OpCode.LIST_TICKETS:
            case OpCode.REPLY_TICKET:
            case OpCode.CLOSE_TICKET:
            case OpCode.ADMIN_LIST_TICKETS:
            case OpCode.CONFIRM_RECEIPT:
            case OpCode.GET_ORDER_DETAIL:
            case OpCode.ADMIN_LIST_ORDERS:
            case OpCode.ADMIN_SHIP_ORDER:
            case OpCode.SAVE_REVIEW:
            case OpCode.GET_PRODUCT_REVIEWS:
            case OpCode.LIST_MY_REVIEWS:
            case OpCode.ADMIN_REPLY_REVIEW:
            case OpCode.ADMIN_SET_STOCK_THRESHOLD:
            case OpCode.ADMIN_LIST_STOCK_ALERTS:
            case OpCode.ADMIN_GET_STOCK_STATUS:
            case OpCode.ADMIN_GET_STATISTICS:
                return true;
            default: return false;
        }
    }
    public static boolean hasPayload(int op) {
        switch (op) {
            case OpCode.ADD_CART_ITEM:
            case OpCode.SET_CART_ITEM:
            case OpCode.APPLY_REFUND:
            case OpCode.ADMIN_REVIEW_REFUND:
            case OpCode.OPEN_TICKET:
            case OpCode.REPLY_TICKET:
            case OpCode.CLOSE_TICKET:
            case OpCode.CONFIRM_RECEIPT:
            case OpCode.GET_ORDER_DETAIL:
            case OpCode.ADMIN_SHIP_ORDER:
            case OpCode.SAVE_REVIEW:
            case OpCode.GET_PRODUCT_REVIEWS:
            case OpCode.ADMIN_REPLY_REVIEW:
            case OpCode.ADMIN_SET_STOCK_THRESHOLD:
            case OpCode.ADMIN_GET_STOCK_STATUS:
            case OpCode.ADMIN_GET_STATISTICS:
                return true;
            default: return false;
        }
    }
    public static boolean isPublic(int op) { return op == OpCode.GET_PRODUCT_REVIEWS; }
    public Object invoke(int op, Object payload, UserDTO user) throws AppException {
        if (op == OpCode.GET_PRODUCT_REVIEWS) return reviews.list(payload(payload, ReviewQuery.class));
        if (user == null) throw new AppException(ErrorCode.FORBIDDEN, "请先登录");
        if (!hasPayload(op) && payload != null) throw new AppException(ErrorCode.VALIDATION, "此操作不接受参数");
        long id = user.getId();
        switch (op) {
            case OpCode.GET_CART: return carts.list(id);
            case OpCode.SET_CART_ITEM: return carts.set(id, payload(payload, OrderItemDTO.class));
            case OpCode.ADD_CART_ITEM: return carts.add(id, payload(payload, CartDelta.class));
            case OpCode.CLEAR_CART: return carts.clear(id);
            case OpCode.CHECKOUT_CART: return carts.checkout(id);
            case OpCode.APPLY_REFUND: return refunds.apply(id, payload(payload, RefundRequest.class));
            case OpCode.LIST_REFUNDS: return refunds.list(id, false);
            case OpCode.ADMIN_LIST_REFUNDS: return refunds.list(id, true);
            case OpCode.ADMIN_REVIEW_REFUND: return refunds.review(id, payload(payload, RefundReviewRequest.class));
            case OpCode.OPEN_TICKET: return support.open(id, payload(payload, OpenTicketRequest.class));
            case OpCode.LIST_TICKETS: return support.list(id, false);
            case OpCode.REPLY_TICKET: return support.reply(id, payload(payload, TicketReplyRequest.class));
            case OpCode.CLOSE_TICKET:
                if (!(payload instanceof Integer) && !(payload instanceof Long))
                    throw new AppException(ErrorCode.VALIDATION, "工单 ID 必须为 Integer 或 Long");
                return support.close(id, ((Number) payload).longValue());
            case OpCode.ADMIN_LIST_TICKETS: return support.list(id, true);
            case OpCode.ADMIN_LIST_ORDERS: return fulfillment.listAll(id);
            case OpCode.ADMIN_SHIP_ORDER: return fulfillment.ship(id, payload(payload, ShipOrderRequest.class));
            case OpCode.GET_ORDER_DETAIL: return fulfillment.detail(id, resourceId(payload));
            case OpCode.CONFIRM_RECEIPT: return fulfillment.receive(id, resourceId(payload));
            case OpCode.SAVE_REVIEW: return reviews.save(id, payload(payload, ReviewRequest.class));
            case OpCode.LIST_MY_REVIEWS: return reviews.mine(id);
            case OpCode.ADMIN_REPLY_REVIEW: return reviews.reply(id, payload(payload, ReviewReplyRequest.class));
            case OpCode.ADMIN_SET_STOCK_THRESHOLD: return inventory.setThreshold(id, payload(payload, StockThresholdRequest.class));
            case OpCode.ADMIN_LIST_STOCK_ALERTS: return inventory.alerts(id);
            case OpCode.ADMIN_GET_STOCK_STATUS: return inventory.get(id, resourceId(payload));
            case OpCode.ADMIN_GET_STATISTICS: return statistics.summarize(id, payload == null ? null : payload(payload, StatisticsQuery.class));
            default: throw new AppException(ErrorCode.NOT_IMPLEMENTED, "未知操作码");
        }
    }
    private static long resourceId(Object value) throws AppException {
        if (!(value instanceof Integer) && !(value instanceof Long)) throw new AppException(ErrorCode.VALIDATION, "ID 必须为 Integer 或 Long");
        return ((Number) value).longValue();
    }
    private static <T> T payload(Object value, Class<T> type) throws AppException {
        if (!type.isInstance(value)) throw new AppException(ErrorCode.VALIDATION, "请求参数类型不正确");
        return type.cast(value);
    }
}
