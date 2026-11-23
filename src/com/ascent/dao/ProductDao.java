package com.ascent.dao;

import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.ProductQuery;
import com.ascent.db.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** 商品持久化；查询参数始终使用占位符。 */
public final class ProductDao {
    private final Database database;

    public ProductDao(Database database) {
        this.database = database;
    }

    /** 空条件不过滤，多个条件取交集；ID 排序保证刷新时顺序稳定。 */
    public List<ProductDTO> list(ProductQuery query) throws SQLException {
        String keyword = query == null ? "" : trim(query.getKeyword());
        String category = query == null ? "" : trim(query.getCategory());
        String sql = "SELECT * FROM products WHERE (? = '' OR "
                + "instr(lower(name), lower(?)) > 0 OR instr(lower(coalesce(cas, '')), lower(?)) > 0 "
                + "OR instr(lower(coalesce(formula, '')), lower(?)) > 0) "
                + "AND (? = '' OR category = ?) ORDER BY id";
        List<ProductDTO> products = new ArrayList<>();
        try (Connection c = database.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 1; i <= 4; i++) ps.setString(i, keyword);
            ps.setString(5, category);
            ps.setString(6, category);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) products.add(map(rs));
            }
        }
        return products;
    }

    public Optional<ProductDTO> find(long id) throws SQLException {
        try (Connection c = database.open()) {
            return find(c, id);
        }
    }

    private Optional<ProductDTO> find(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM products WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /**
     * 保存并在同一事务中读取实际落库结果。旧请求不带规格时保留原规格，响应也必须返回保留值。
     * 写锁一直持有到读取完成，避免另一连接修改/删除后导致响应与本次保存不一致。
     */
    public Optional<ProductDTO> save(ProductDTO product) throws SQLException {
        boolean insert = product.getId() == 0;
        String sql = insert
                ? "INSERT INTO products (name, cas, image, formula, price_cents, stock, category, spec) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                : "UPDATE products SET name=?, cas=?, image=?, formula=?, price_cents=?, stock=?, category=?, spec=coalesce(?, spec) WHERE id=?";
        try (Connection c = database.open()) {
            c.setAutoCommit(false);
            try {
                long id = product.getId();
                try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    bind(ps, product);
                    if (!insert) ps.setLong(9, id);
                    if (ps.executeUpdate() == 0) {
                        c.rollback();
                        return Optional.empty();
                    }
                    if (insert) {
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            if (!keys.next()) throw new SQLException("插入商品后没有拿到主键");
                            id = keys.getLong(1);
                        }
                    }
                }
                ProductDTO saved = find(c, id).orElseThrow(() -> new SQLException("找不到刚保存的商品"));
                c.commit();
                return Optional.of(saved);
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
        }
    }

    /** 外键约束阻止删除已被历史订单引用的商品，由 Service 转换为业务错误。 */
    public boolean delete(long id) throws SQLException {
        try (Connection c = database.open();
             PreparedStatement ps = c.prepareStatement("DELETE FROM products WHERE id=?")) {
            ps.setLong(1, id);
            return ps.executeUpdate() == 1;
        }
    }

    private static void bind(PreparedStatement ps, ProductDTO p) throws SQLException {
        ps.setString(1, p.getName().trim());
        ps.setString(2, p.getCas());
        ps.setString(3, p.getImage());
        ps.setString(4, p.getFormula());
        ps.setLong(5, p.getPriceCents());
        ps.setInt(6, p.getStock());
        ps.setString(7, trim(p.getCategory()));
        ps.setString(8, p.getSpec());
    }

    private static ProductDTO map(ResultSet rs) throws SQLException {
        return new ProductDTO(rs.getLong("id"), rs.getString("name"), rs.getString("cas"),
                rs.getString("image"), rs.getString("formula"), rs.getLong("price_cents"),
                rs.getInt("stock"), rs.getString("category"), rs.getString("spec"));
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
