package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import com.ascent.store.StoreState;
import java.util.*;
import java.util.stream.Collectors;

/** 按商品设置低库存阈值；只查询实时库存，不额外保存容易过期的告警记录。 */
public final class InventoryService extends FileBusinessService {
    static final int DEFAULT_THRESHOLD = 10;
    public InventoryService(FileStore store) { super(store); }
    static int threshold(StoreState s, long id) { return s.getStockThresholds().getOrDefault(id, DEFAULT_THRESHOLD); }
    static boolean low(StoreState s, ProductDTO p) { return p.getStock() <= threshold(s, p.getId()); }
    private static StockAlertDTO status(StoreState s, ProductDTO p) {
        return new StockAlertDTO(p, threshold(s, p.getId()), p.getStock() == 0 ? "OUT_OF_STOCK" : low(s, p) ? "LOW_STOCK" : "NORMAL");
    }
    public StockAlertDTO setThreshold(long adminId, StockThresholdRequest request) throws AppException {
        if (request == null || request.getProductId() <= 0 || request.getThreshold() < 0) throw invalid("商品 ID 无效或预警阈值为负数");
        return run(true, s -> {
            admin(s, adminId);
            ProductDTO product = s.getProducts().get(request.getProductId());
            if (product == null) throw missing("商品");
            s.getStockThresholds().put(product.getId(), request.getThreshold());
            return status(s, product);
        });
    }
    public StockAlertDTO get(long adminId, long productId) throws AppException {
        if (productId <= 0) throw invalid("商品 ID 无效");
        return run(false, s -> {
            admin(s, adminId);
            ProductDTO product = s.getProducts().get(productId);
            if (product == null) throw missing("商品");
            return status(s, product);
        });
    }
    public List<StockAlertDTO> alerts(long adminId) throws AppException {
        return run(false, s -> {
            admin(s, adminId);
            return s.getProducts().values().stream().filter(p -> low(s, p))
                    .sorted(Comparator.comparingInt(ProductDTO::getStock).thenComparingLong(ProductDTO::getId))
                    .map(p -> status(s, p)).collect(Collectors.toList());
        });
    }
}
