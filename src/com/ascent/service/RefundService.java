package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import com.ascent.store.StoreState;
import java.util.*;
import java.util.stream.Collectors;

/** 课程演示的整单售后退款；不接支付渠道，审核通过只记账并恢复原订单数量。 */
public final class RefundService extends FileBusinessService {
    public RefundService(FileStore store) { super(store); }
    public RefundDTO apply(long userId, RefundRequest request) throws AppException {
        if (request == null || request.getOrderId() <= 0) throw invalid("订单 ID 无效");
        String reason = text(request.getReason(), 500, "售后原因");
        return run(true, s -> {
            actor(s, userId);
            OrderDTO order = s.getOrders().get(request.getOrderId());
            // 他人订单与不存在订单都返回未找到，避免泄漏其他用户的订单信息。
            if (order == null || order.getUserId() != userId) throw missing("订单");
            if (!Arrays.asList("CREATED", "SHIPPED", "COMPLETED").contains(order.getStatus())) throw invalid("该订单正在售后或已经退款");
            RefundDTO refund = new RefundDTO(s.nextRefundId(), order.getId(), userId, order.getTotalCents(),
                    reason, "PENDING", null, now(), null, order.getStatus());
            s.getRefunds().put(refund.getId(), refund);
            status(s, order, "REFUND_PENDING", userId, "申请售后退款");
            return refund;
        });
    }
    public List<RefundDTO> list(long userId, boolean all) throws AppException {
        return run(false, s -> {
            if (all) admin(s, userId); else actor(s, userId);
            return s.getRefunds().values().stream().filter(r -> all || r.getUserId() == userId)
                    .sorted(Comparator.comparingLong(RefundDTO::getId).reversed()).collect(Collectors.toList());
        });
    }
    public RefundDTO review(long adminId, RefundReviewRequest request) throws AppException {
        if (request == null || request.getRefundId() <= 0) throw invalid("售后 ID 无效");
        String note = text(request.getNote(), 500, "审核说明");
        return run(true, s -> {
            admin(s, adminId);
            RefundDTO refund = s.getRefunds().get(request.getRefundId());
            if (refund == null) throw missing("售后申请");
            if (!"PENDING".equals(refund.getStatus())) throw invalid("该申请已审核，不能重复处理");
            OrderDTO order = s.getOrders().get(refund.getOrderId());
            if (!"REFUND_PENDING".equals(order.getStatus())) throw invalid("订单状态不允许审核");
            if (request.isApproved()) {
                for (OrderItemDTO item : order.getItems()) {
                    ProductDTO p = s.getProducts().get(item.getProductId());
                    // 只恢复原数量，保留管理员在售后期间修改的价格、名称及其他字段。
                    s.getProducts().put(p.getId(), new ProductDTO(p.getId(), p.getName(), p.getCas(), p.getImage(),
                            p.getFormula(), p.getPriceCents(), Math.addExact(p.getStock(), item.getQuantity()), p.getCategory(), p.getSpec()));
                }
            }
            RefundDTO reviewed = new RefundDTO(refund.getId(), refund.getOrderId(), refund.getUserId(), refund.getAmountCents(),
                    refund.getReason(), request.isApproved() ? "APPROVED" : "REJECTED", note, refund.getCreatedAt(), now(), refund.getPreviousOrderStatus());
            s.getRefunds().put(reviewed.getId(), reviewed);
            status(s, order, request.isApproved() ? "REFUNDED" : refund.getPreviousOrderStatus(), adminId,
                    request.isApproved() ? "售后审核通过" : "售后审核拒绝，恢复原状态");
            return reviewed;
        });
    }
    private static void status(StoreState s, OrderDTO order, String status, long actorId, String note) {
        s.recordOrder(new OrderDTO(order.getId(), order.getUserId(), order.getTotalCents(),
                status, order.getCreatedAt(), order.getItems()), actorId, note);
    }
}
