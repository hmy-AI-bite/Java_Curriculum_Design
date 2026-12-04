package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.*;
import com.ascent.dao.OrderDao;
import com.ascent.store.FileStore;
import com.ascent.store.StoreState;
import java.util.*;

/** 按用户持久化购物车；保存绝对数量，避免重试添加导致数量翻倍。 */
public final class CartService extends FileBusinessService {
    public CartService(FileStore store) { super(store); }
    public List<CartLineDTO> list(long userId) throws AppException {
        return run(false, s -> { actor(s, userId); return lines(s, userId); });
    }
    /** 数量为零移除；购物车不预占库存，结算时再次核验实时库存和价格。 */
    public List<CartLineDTO> set(long userId, OrderItemDTO item) throws AppException {
        if (item == null || item.getProductId() <= 0 || item.getQuantity() < 0) throw invalid("商品 ID 必须为正，数量不能为负");
        return run(true, s -> {
            actor(s, userId);
            Map<Long, Integer> cart = s.getCarts().computeIfAbsent(userId, ignored -> new LinkedHashMap<>());
            if (item.getQuantity() == 0) cart.remove(item.getProductId());
            else {
                ProductDTO p = s.getProducts().get(item.getProductId());
                if (p == null) throw missing("商品");
                if (p.getStock() < item.getQuantity()) throw new AppException(ErrorCode.STOCK_NOT_ENOUGH, "库存不足");
                cart.put(p.getId(), item.getQuantity());
            }
            if (cart.isEmpty()) s.getCarts().remove(userId);
            return lines(s, userId);
        });
    }
    public Boolean clear(long userId) throws AppException {
        return run(true, s -> { actor(s, userId); s.getCarts().remove(userId); return true; });
    }
    public OrderDTO checkout(long userId) throws AppException {
        return run(true, s -> {
            actor(s, userId);
            Map<Long, Integer> cart = s.getCarts().getOrDefault(userId, Collections.emptyMap());
            // 扣库存、建订单和清购物车同一次提交，缺货或写盘失败时全部保留原状。
            OrderDTO order = OrderDao.createInState(s, userId, cart);
            s.getCarts().remove(userId);
            return order;
        });
    }
    private static List<CartLineDTO> lines(StoreState s, long userId) {
        List<CartLineDTO> result = new ArrayList<>();
        s.getCarts().getOrDefault(userId, Collections.emptyMap()).forEach((id, qty) ->
                result.add(new CartLineDTO(id, qty, s.getProducts().get(id))));
        return result;
    }
}
