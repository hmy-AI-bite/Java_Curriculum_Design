package com.ascent.dao;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.ProductQuery;
import com.ascent.store.FileStore;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/** 使用集合筛选商品；旧客户端不带规格时保留原规格并返回实际保存值。 */
public final class ProductDao {
    private final FileStore store;
    public ProductDao(FileStore store) { this.store = store; }
    public List<ProductDTO> list(ProductQuery query) throws IOException {
        String keyword = query == null ? "" : trim(query.getKeyword()).toLowerCase(Locale.ROOT);
        String category = query == null ? "" : trim(query.getCategory());
        String field = query == null ? "" : trim(query.getField()).toLowerCase(Locale.ROOT);
        return store.read(state -> state.getProducts().values().stream()
                .filter(p -> category.isEmpty() || category.equals(p.getCategory()))
                .filter(p -> keyword.isEmpty() || matches(p, field, keyword))
                .sorted(Comparator.comparingLong(ProductDTO::getId)).collect(Collectors.toList()));
    }
    public Optional<ProductDTO> find(long id) throws IOException {
        return store.read(state -> Optional.ofNullable(state.getProducts().get(id)));
    }
    public Optional<ProductDTO> save(ProductDTO product) throws IOException, AppException {
        return store.transact(state -> {
            long id = product.getId();
            ProductDTO previous = state.getProducts().get(id);
            if (id != 0 && previous == null) return Optional.empty();
            if (id == 0) id = state.nextProductId();
            String spec = product.getSpec() == null && previous != null ? previous.getSpec() : product.getSpec();
            ProductDTO saved = new ProductDTO(id, product.getName().trim(), product.getCas(), product.getImage(),
                    product.getFormula(), product.getPriceCents(), product.getStock(), trim(product.getCategory()), spec);
            state.getProducts().put(id, saved);
            return Optional.of(saved);
        });
    }
    /** 主动检查历史订单引用，避免删除后订单关联丢失。 */
    public boolean delete(long id) throws IOException, AppException {
        return store.transact(state -> {
            boolean referenced = state.getOrders().values().stream().flatMap(o -> o.getItems().stream())
                    .anyMatch(item -> item.getProductId() == id);
            if (referenced) throw new AppException(ErrorCode.VALIDATION, "商品已被订单引用，不能删除");
            boolean removed = state.getProducts().remove(id) != null;
            if (removed) state.getStockThresholds().remove(id); // 同一事务清除阈值，避免悬空引用。
            return removed;
        });
    }
    /** 未知字段退回原有三字段搜索；不把分类悄悄加入旧 105 的匹配范围。 */
    private static boolean matches(ProductDTO product, String field, String keyword) {
        switch (field) {
            case "name": return contains(product.getName(), keyword);
            case "cas": return contains(product.getCas(), keyword);
            case "formula": return contains(product.getFormula(), keyword);
            default: return contains(product.getName(), keyword) || contains(product.getCas(), keyword)
                    || contains(product.getFormula(), keyword);
        }
    }
    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }
    private static String trim(String value) { return value == null ? "" : value.trim(); }
}
