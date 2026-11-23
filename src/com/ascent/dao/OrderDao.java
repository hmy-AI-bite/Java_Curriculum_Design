package com.ascent.dao;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.OrderDTO;
import com.ascent.common.dto.OrderItemDTO;
import com.ascent.db.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 一个订单的库存、订单头和明细必须在同一连接、同一事务中写入。 */
public final class OrderDao {
    private final Database database;

    public OrderDao(Database database) {
        this.database = database;
    }

    public OrderDTO create(long userId, Map<Long, Integer> quantities) throws SQLException, AppException {
        try (Connection c = database.open(); Statement transaction = c.createStatement()) {
            // SQLite 提前取得写锁，避免 DEFERRED 事务从读锁升级时立即 SQLITE_BUSY。
            // busy_timeout 让其他连接等待；库存仍使用条件 UPDATE 做最终校验。
            transaction.execute("BEGIN IMMEDIATE");
            try {
                List<OrderItemDTO> items = new ArrayList<>();
                long total = 0;
                for (Map.Entry<Long, Integer> item : quantities.entrySet()) {
                    long productId = item.getKey();
                    int quantity = item.getValue();
                    long price;
                    String name;
                    int stock;
                    try (PreparedStatement ps = c.prepareStatement("SELECT name, price_cents, stock FROM products WHERE id=?")) {
                        ps.setLong(1, productId);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) throw new AppException(ErrorCode.NOT_FOUND, "商品不存在: " + productId);
                            name = rs.getString("name");
                            price = rs.getLong("price_cents");
                            stock = rs.getInt("stock");
                        }
                    }
                    total = Math.addExact(total, Math.multiplyExact(price, (long) quantity));
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE products SET stock=stock-? WHERE id=? AND stock>=?")) {
                        ps.setInt(1, quantity);
                        ps.setLong(2, productId);
                        ps.setInt(3, quantity);
                        if (ps.executeUpdate() != 1) {
                            throw new AppException(ErrorCode.STOCK_NOT_ENOUGH, name + "库存不足，剩余 " + stock);
                        }
                    }
                    items.add(new OrderItemDTO(productId, quantity, name, price));
                }
                long orderId;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO orders (user_id, total_cents) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, userId);
                    ps.setLong(2, total);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("插入订单后没有拿到主键");
                        orderId = keys.getLong(1);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO order_items (order_id, product_id, quantity, unit_price_cents, product_name) VALUES (?, ?, ?, ?, ?)")) {
                    for (int i = 0; i < items.size(); i++) {
                        ps.setLong(1, orderId);
                        ps.setLong(2, items.get(i).getProductId());
                        ps.setInt(3, items.get(i).getQuantity());
                        ps.setLong(4, items.get(i).getUnitPriceCents());
                        ps.setString(5, items.get(i).getProductName());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                String createdAt;
                try (PreparedStatement ps = c.prepareStatement("SELECT created_at FROM orders WHERE id=?")) {
                    ps.setLong(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("找不到刚插入的订单");
                        createdAt = rs.getString(1);
                    }
                }
                OrderDTO order = new OrderDTO(orderId, userId, total, "CREATED", createdAt, items);
                transaction.execute("COMMIT");
                return order;
            } catch (SQLException | AppException | RuntimeException e) {
                try {
                    transaction.execute("ROLLBACK");
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
        }
    }

    public List<OrderDTO> listByUser(long userId) throws SQLException {
        // 一次联表读取保持订单头/明细来自同一查询快照，并避免 N+1 次查询。
        String sql = "SELECT o.id, o.user_id, o.total_cents, o.status, o.created_at, i.product_id, i.quantity, "
                + "i.product_name, i.unit_price_cents "
                + "FROM orders o JOIN order_items i ON i.order_id=o.id WHERE o.user_id=? ORDER BY o.id DESC, i.id";
        List<OrderDTO> orders = new ArrayList<>();
        try (Connection c = database.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                long id = -1;
                long total = 0;
                String status = null;
                String createdAt = null;
                List<OrderItemDTO> items = new ArrayList<>();
                while (rs.next()) {
                    long nextId = rs.getLong("id");
                    if (id != nextId) {
                        if (id != -1) orders.add(new OrderDTO(id, userId, total, status, createdAt, items));
                        id = nextId;
                        total = rs.getLong("total_cents");
                        status = rs.getString("status");
                        createdAt = rs.getString("created_at");
                        items = new ArrayList<>();
                    }
                    items.add(new OrderItemDTO(rs.getLong("product_id"), rs.getInt("quantity"),
                            rs.getString("product_name"), rs.getLong("unit_price_cents")));
                }
                if (id != -1) orders.add(new OrderDTO(id, userId, total, status, createdAt, items));
            }
        }
        return orders;
    }
}
