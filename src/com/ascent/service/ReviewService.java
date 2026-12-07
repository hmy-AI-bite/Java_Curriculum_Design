package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/** 已完成订单的商品评价；公开数据不包含内部订单和账号标识。 */
public final class ReviewService extends FileBusinessService {
    public ReviewService(FileStore store) { super(store); }
    /** 同一订单同一商品只保留一条，重复保存修改原记录；再次购买可新增评价。 */
    public ReviewDTO save(long userId, ReviewRequest request) throws AppException {
        if (request == null || request.getOrderId() <= 0 || request.getProductId() <= 0
                || request.getRating() < 1 || request.getRating() > 5) throw invalid("订单、商品 ID 无效或评分不在 1–5 星范围内");
        String content = text(request.getContent(), 500, "评价内容");
        return run(true, s -> {
            actor(s, userId);
            OrderDTO order = s.getOrders().get(request.getOrderId());
            if (order == null || order.getUserId() != userId) throw missing("本人订单");
            if (!"COMPLETED".equals(order.getStatus())) throw invalid("仅已完成且未处于售后的订单可新增或修改评价");
            if (order.getItems().stream().noneMatch(i -> i.getProductId() == request.getProductId())) throw invalid("订单不包含该商品");
            ReviewDTO previous = s.getReviews().values().stream().filter(r -> r.getOrderId() == order.getId()
                    && r.getProductId() == request.getProductId()).findFirst().orElse(null);
            String time = now();
            ReviewDTO review = new ReviewDTO(previous == null ? s.nextReviewId() : previous.getId(), order.getId(), request.getProductId(), userId,
                    request.getRating(), content, previous == null ? time : previous.getCreatedAt(), time,
                    previous == null ? null : previous.getAdminReply(), previous == null ? 0 : previous.getReplyBy(),
                    previous == null ? null : previous.getRepliedAt());
            s.getReviews().put(review.getId(), review);
            return review;
        });
    }
    public List<ReviewDTO> mine(long userId) throws AppException {
        return run(false, s -> {
            actor(s, userId);
            return s.getReviews().values().stream().filter(r -> r.getUserId() == userId)
                    .sorted(Comparator.comparingLong(ReviewDTO::getId).reversed()).collect(Collectors.toList());
        });
    }
    public ReviewDTO reply(long adminId, ReviewReplyRequest request) throws AppException {
        if (request == null || request.getReviewId() <= 0) throw invalid("评价 ID 无效");
        String reply = text(request.getReply(), 500, "评价回复");
        return run(true, s -> {
            admin(s, adminId);
            ReviewDTO r = s.getReviews().get(request.getReviewId());
            if (r == null) throw missing("评价");
            ReviewDTO updated = new ReviewDTO(r.getId(), r.getOrderId(), r.getProductId(), r.getUserId(), r.getRating(), r.getContent(),
                    r.getCreatedAt(), r.getUpdatedAt(), reply, adminId, now());
            s.getReviews().put(updated.getId(), updated);
            return updated;
        });
    }
    /** 星级筛选只影响分页结果；平均分、数量与分布始终覆盖该商品全部评价。 */
    public ReviewPageDTO list(ReviewQuery query) throws AppException {
        if (query == null || query.getProductId() <= 0 || query.getRating() < 0 || query.getRating() > 5
                || query.getPage() < 1 || query.getPageSize() < 1 || query.getPageSize() > 50) throw invalid("评价查询参数无效；每页 1–50 条");
        return run(false, s -> {
            if (!s.getProducts().containsKey(query.getProductId())) throw missing("商品");
            List<ReviewDTO> all = s.getReviews().values().stream().filter(r -> r.getProductId() == query.getProductId())
                    .sorted(Comparator.comparingLong(ReviewDTO::getId).reversed()).collect(Collectors.toList());
            Map<Integer, Long> counts = new LinkedHashMap<>();
            for (int i = 1; i <= 5; i++) counts.put(i, 0L);
            long sum = 0;
            for (ReviewDTO r : all) { counts.put(r.getRating(), counts.get(r.getRating()) + 1); sum = Math.addExact(sum, r.getRating()); }
            List<ReviewDTO> matched = all.stream().filter(r -> query.getRating() == 0 || r.getRating() == query.getRating()).collect(Collectors.toList());
            List<ProductReviewDTO> rows = new ArrayList<>();
            // 先用 long 计算偏移，超大页号返回空页，不能溢出后误读其他页。
            long start = ((long) query.getPage() - 1) * query.getPageSize();
            for (long i = start; i < Math.min((long) matched.size(), start + query.getPageSize()); i++) {
                ReviewDTO r = matched.get((int) i);
                String username = s.getUsers().get(r.getUserId()).getUsername();
                String display = username.substring(0, username.offsetByCodePoints(0, 1)) + "***";
                rows.add(new ProductReviewDTO(r.getId(), r.getProductId(), display, r.getRating(), r.getContent(), r.getAdminReply(),
                        r.getCreatedAt(), r.getUpdatedAt(), r.getRepliedAt(), "REFUNDED".equals(s.getOrders().get(r.getOrderId()).getStatus())));
            }
            BigDecimal average = all.isEmpty() ? new BigDecimal("0.00")
                    : BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(all.size()), 2, RoundingMode.HALF_UP);
            return new ReviewPageDTO(query.getProductId(), all.size(), average, counts, matched.size(), query.getPage(), query.getPageSize(), rows);
        });
    }
}
