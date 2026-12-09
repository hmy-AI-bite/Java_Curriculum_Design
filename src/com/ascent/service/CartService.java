package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.*;
import com.ascent.dao.OrderDao;
import com.ascent.store.FileStore;
import com.ascent.store.StoreState;
import java.util.*;

/** 按用户持久化购物车；支持绝对数量设置与单事务内的增量操作。 */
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
            return update(s, userId, item.getProductId(), item.getQuantity());
        });
    }
    /**
     * 同一文件事务内读取、加减、校验并保存，避免两端加购覆盖。
     * 增量请求不是幂等操作；网络结果不确定时应先查询，不能盲目重放。
     */
    public List<CartLineDTO> add(long userId, CartDelta item) throws AppException {
        if (item == null || item.getProductId() <= 0 || item.getDelta() == 0)
            throw invalid("商品 ID 必须为正，增减数量不能为零");
        return run(true, s -> {
            actor(s, userId);
            int current = s.getCarts().getOrDefault(userId, Collections.emptyMap())
                    .getOrDefault(item.getProductId(), 0);
            // 精确加法先阻止正向溢出；负数结果归零，已删除商品仍可减购移除。
            int quantity = Math.max(0, Math.addExact(current, item.getDelta()));
            return update(s, userId, item.getProductId(), quantity);
        });
    }
    /** 设置和增量操作共用库存校验；购物车不扣减或预占库存。 */
    private static List<CartLineDTO> update(StoreState s, long userId, long productId, int quantity) throws AppException {
        Map<Long, Integer> cart = s.getCarts().computeIfAbsent(userId, ignored -> new LinkedHashMap<>());
        if (quantity == 0) cart.remove(productId);
        else {
            ProductDTO product = s.getProducts().get(productId);
            if (product == null) throw missing("商品");
            if (product.getStock() < quantity) throw new AppException(ErrorCode.STOCK_NOT_ENOUGH, "库存不足");
            cart.put(productId, quantity);
        }
        if (cart.isEmpty()) s.getCarts().remove(userId);
        return lines(s, userId);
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
