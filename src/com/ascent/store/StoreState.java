package com.ascent.store;

import com.ascent.common.dto.*;
import com.ascent.dao.UserRecord;
import java.io.IOException;
import java.io.Serializable;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** 完整文件快照；账号、商品、订单一起保存，避免只写成功一半。 */
public final class StoreState implements Serializable {
    private static final long serialVersionUID = 1L;
    private final int version = 1;
    private final Map<Long, UserRecord> users = new LinkedHashMap<>();
    private final Map<Long, ProductDTO> products = new LinkedHashMap<>();
    private final Map<Long, OrderDTO> orders = new LinkedHashMap<>();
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
    }
    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
