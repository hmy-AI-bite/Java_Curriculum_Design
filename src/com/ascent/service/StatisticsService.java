package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** 在同一只读快照内统计订单群组；退款冲减以当前已批准状态为准，不冒充实际支付收入。 */
public final class StatisticsService extends FileBusinessService {
    public StatisticsService(FileStore store) { super(store); }
    public StatisticsDTO summarize(long adminId, StatisticsQuery request) throws AppException {
        StatisticsQuery query = request == null ? new StatisticsQuery(null, null, 10) : request;
        LocalDate from = date(query.getFromDate()), to = date(query.getToDate());
        if (query.getTopLimit() < 1 || query.getTopLimit() > 50 || (from != null && to != null && from.isAfter(to)))
            throw invalid("统计日期范围无效或排行条数不在 1–50 范围");
        return run(false, s -> {
            admin(s, adminId);
            Map<String, Long> statuses = new LinkedHashMap<>();
            for (String status : Arrays.asList("CREATED", "SHIPPED", "COMPLETED", "REFUND_PENDING", "REFUNDED")) statuses.put(status, 0L);
            Map<Long, long[]> sales = new LinkedHashMap<>();
            long count = 0, amount = 0, refunds = 0, refundAmount = 0, orderedQuantity = 0, refundQuantity = 0;
            for (OrderDTO order : s.getOrders().values()) {
                LocalDate created;
                try { created = LocalDate.parse(order.getCreatedAt().substring(0, 10)); }
                catch (DateTimeParseException | IndexOutOfBoundsException e) { throw new IOException("订单创建日期格式无效", e); }
                if ((from != null && created.isBefore(from)) || (to != null && created.isAfter(to))) continue;
                count++;
                amount = Math.addExact(amount, order.getTotalCents());
                statuses.put(order.getStatus(), statuses.get(order.getStatus()) + 1);
                boolean refunded = "REFUNDED".equals(order.getStatus());
                if (refunded) { refunds++; refundAmount = Math.addExact(refundAmount, order.getTotalCents()); }
                for (OrderItemDTO item : order.getItems()) {
                    long lineAmount = Math.multiplyExact(item.getUnitPriceCents(), (long) item.getQuantity());
                    long[] aggregate = sales.computeIfAbsent(item.getProductId(), ignored -> new long[4]);
                    aggregate[0] = Math.addExact(aggregate[0], item.getQuantity());
                    aggregate[1] = Math.addExact(aggregate[1], lineAmount);
                    orderedQuantity = Math.addExact(orderedQuantity, item.getQuantity());
                    if (refunded) {
                        aggregate[2] = Math.addExact(aggregate[2], item.getQuantity());
                        aggregate[3] = Math.addExact(aggregate[3], lineAmount);
                        refundQuantity = Math.addExact(refundQuantity, item.getQuantity());
                    }
                }
            }
            List<ProductSalesDTO> ranking = new ArrayList<>();
            for (Map.Entry<Long, long[]> entry : sales.entrySet()) {
                long[] a = entry.getValue();
                ranking.add(new ProductSalesDTO(entry.getKey(), s.getProducts().get(entry.getKey()).getName(),
                        a[0], a[1], a[2], a[3], Math.subtractExact(a[0], a[2]), Math.subtractExact(a[1], a[3])));
            }
            ranking.sort(Comparator.comparingLong(ProductSalesDTO::getNetQuantity).reversed()
                    .thenComparing(Comparator.comparingLong(ProductSalesDTO::getNetAmountCents).reversed())
                    .thenComparingLong(ProductSalesDTO::getProductId));
            if (ranking.size() > query.getTopLimit()) ranking = new ArrayList<>(ranking.subList(0, query.getTopLimit()));
            long lowStock = s.getProducts().values().stream().filter(p -> InventoryService.low(s, p)).count();
            return new StatisticsDTO(from == null ? null : from.toString(), to == null ? null : to.toString(), count, amount,
                    refunds, refundAmount, Math.subtractExact(amount, refundAmount), orderedQuantity,
                    Math.subtractExact(orderedQuantity, refundQuantity), s.getUsers().size(), s.getProducts().size(), lowStock, statuses, ranking);
        });
    }
    private static LocalDate date(String value) throws AppException {
        if (value == null || value.trim().isEmpty()) return null;
        try { return LocalDate.parse(value.trim()); }
        catch (DateTimeParseException e) { throw invalid("日期须为有效的 yyyy-MM-dd"); }
    }
}
