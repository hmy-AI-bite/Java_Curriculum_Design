package com.ascent.dao;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.OrderDTO;
import com.ascent.common.dto.OrderItemDTO;
import com.ascent.common.dto.ProductDTO;
import com.ascent.store.FileStore;
import com.ascent.store.StoreState;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 整单在独占锁中计算并写成一份快照；异常时丢弃本次修改，原文件不变。 */
public final class OrderDao {
    private final FileStore store;
    public OrderDao(FileStore store) { this.store = store; }
    public OrderDTO create(long userId, Map<Long, Integer> quantities) throws IOException, AppException {
        return store.transact(state -> createInState(state, userId, quantities));
    }

    /** 复用整单规则；仅在外层 FileStore 事务内调用，购物车结算不得嵌套获取文件锁。 */
    public static OrderDTO createInState(StoreState state, long userId, Map<Long, Integer> quantities) throws AppException {
        if (quantities.isEmpty()) throw new AppException(ErrorCode.VALIDATION, "购物车不能为空");
        if (!state.getUsers().containsKey(userId)) throw new AppException(ErrorCode.FORBIDDEN, "用户不存在，请重新登录");
        List<OrderItemDTO> items = new ArrayList<>();
        long total = 0;
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            ProductDTO p = state.getProducts().get(entry.getKey());
            if (p == null) throw new AppException(ErrorCode.NOT_FOUND, "商品不存在: " + entry.getKey());
            int quantity = entry.getValue();
            if (quantity <= 0) throw new AppException(ErrorCode.VALIDATION, "购买数量必须为正整数");
            if (p.getStock() < quantity) throw new AppException(ErrorCode.STOCK_NOT_ENOUGH,
                    p.getName() + "库存不足，剩余 " + p.getStock());
            total = Math.addExact(total, Math.multiplyExact(p.getPriceCents(), (long) quantity));
            items.add(new OrderItemDTO(p.getId(), quantity, p.getName(), p.getPriceCents()));
            state.getProducts().put(p.getId(), new ProductDTO(p.getId(), p.getName(), p.getCas(), p.getImage(),
                    p.getFormula(), p.getPriceCents(), p.getStock() - quantity, p.getCategory(), p.getSpec()));
        }
        OrderDTO order = new OrderDTO(state.nextOrderId(), userId, total, "CREATED",
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")), items);
        state.getOrders().put(order.getId(), order);
        return order;
    }
    public List<OrderDTO> listByUser(long userId) throws IOException {
        return store.read(state -> state.getOrders().values().stream().filter(o -> o.getUserId() == userId)
                .sorted(Comparator.comparingLong(OrderDTO::getId).reversed()).collect(Collectors.toList()));
    }
}
