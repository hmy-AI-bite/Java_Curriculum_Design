package com.ascent.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class SchemaUpgradeTest {
    @TempDir Path temp;

    @Test void upgradesW1DatabaseWithoutLosingDataAndCanRunTwice() throws Exception {
        Database database = new Database(temp.resolve("w1.db").toString());
        try (Connection c = database.open(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE users (id INTEGER PRIMARY KEY, username TEXT, password_hash TEXT, salt TEXT, role TEXT)");
            s.execute("CREATE TABLE products (id INTEGER PRIMARY KEY, name TEXT, cas TEXT, image TEXT, formula TEXT, "
                    + "price_cents INTEGER, stock INTEGER, category TEXT)");
            s.execute("CREATE TABLE orders (id INTEGER PRIMARY KEY, user_id INTEGER, total_cents INTEGER, status TEXT, created_at TEXT)");
            s.execute("CREATE TABLE order_items (id INTEGER PRIMARY KEY, order_id INTEGER, product_id INTEGER, quantity INTEGER, unit_price_cents INTEGER)");
            s.execute("INSERT INTO users VALUES (1, 'alice', 'hash', 'salt', 'USER')");
            s.execute("INSERT INTO products VALUES (5, '旧商品', 'cas', 'ss.jpg', 'C', 100, 8, '西药')");
            s.execute("INSERT INTO orders VALUES (7, 1, 200, 'CREATED', '2026-11-23 12:00:00')");
            s.execute("INSERT INTO order_items VALUES (9, 7, 5, 2, 100)");
        }
        SchemaInitializer initializer = new SchemaInitializer(database);
        initializer.initialize();
        try (Connection c = database.open(); Statement s = c.createStatement()) {
            // 后续改名不应在第二次启动时覆盖已填充的历史快照。
            s.executeUpdate("UPDATE products SET name='新名', spec='280g' WHERE id=5");
        }
        initializer.initialize();
        try (Connection c = database.open(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT p.stock, p.spec, i.product_name, i.unit_price_cents, o.total_cents "
                     + "FROM products p JOIN order_items i ON i.product_id=p.id JOIN orders o ON o.id=i.order_id")) {
            assertTrue(rs.next());
            assertEquals(8, rs.getInt("stock"));
            assertEquals("280g", rs.getString("spec"));
            assertEquals("旧商品", rs.getString("product_name"));
            assertEquals(100, rs.getLong("unit_price_cents"));
            assertEquals(200, rs.getLong("total_cents"));
            assertFalse(rs.next());
        }
    }
}
