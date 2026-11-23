package com.ascent.db;

import com.ascent.common.Role;
import com.ascent.dao.UserDao;
import com.ascent.dao.UserRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * W1 迁移测试：用 UTF-8 临时文件模拟旧数据，验证编码、价格换算、密码哈希。
 *
 * <p>提示：这个测试是“编码问题”的回归测试。
 * 如果有人把 UTF-8 改成其他编码读取，这里会失败。</p>
 */
class DataMigrationTest {

    @TempDir
    Path tempDir;

    @Test void acceptsEmptyOptionalProductColumns() throws Exception {
        Path product = tempDir.resolve("product.db");
        Files.write(product, Arrays.asList("药品,,,,12.34,10盒,西药"), StandardCharsets.UTF_8);
        Database database = new Database(tempDir.resolve("optional.db").toString());
        new SchemaInitializer(database).initialize();
        new DataMigration(database, product, null).migrateIfEmpty();
        try (Connection c = database.open(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT cas, image, formula, price_cents, spec FROM products")) {
            assertTrue(rs.next());
            assertEquals("", rs.getString("cas"));
            assertEquals("", rs.getString("image"));
            assertEquals("", rs.getString("formula"));
            assertEquals(1234, rs.getLong("price_cents"));
            assertEquals("10盒", rs.getString("spec"));
        }
    }

    @Test void malformedUserRowDoesNotExposePasswordAndRollsBack() throws Exception {
        Path user = tempDir.resolve("user.db");
        Files.write(user, Arrays.asList("valid,secret123,0", "broken,sensitive-password,0,extra"), StandardCharsets.UTF_8);
        Database database = new Database(tempDir.resolve("invalid.db").toString());
        new SchemaInitializer(database).initialize();
        IOException error = assertThrows(IOException.class,
                () -> new DataMigration(database, null, user).migrateIfEmpty());
        assertTrue(error.getMessage().contains("2"));
        assertFalse(error.getMessage().contains("sensitive-password"));
        assertEquals(0, new UserDao(database).count());
    }

    @Test
    void migratesLegacyUtf8Data() throws Exception {
        Path productFile = tempDir.resolve("product.db");
        Path userFile = tempDir.resolve("user.db");

        Files.write(productFile, Arrays.asList(
                "产品1,177900-48-8,ss.jpg,C12H22N2O1,1100,280g,西药",
                "产品2,177901-48-8,ss.jpg,C12H22N2O2,280,100,保健药"
        ), StandardCharsets.UTF_8);

        Files.write(userFile, Arrays.asList(
                "user1,1,0"
        ), StandardCharsets.UTF_8);

        Database database = new Database(tempDir.resolve("migrate.db").toString());
        new SchemaInitializer(database).initialize();

        new DataMigration(database, productFile, userFile).migrateIfEmpty();

        try (Connection connection = database.open();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT name, price_cents, stock, category, spec FROM products ORDER BY id")) {
            assertTrue(rs.next());
            assertEquals("产品1", rs.getString("name"));
            assertEquals(110000L, rs.getLong("price_cents"));
            assertEquals(280, rs.getInt("stock")); // "280g" 取数字部分
            assertEquals("280g", rs.getString("spec"));
            assertEquals("西药", rs.getString("category"));
        }

        UserDao userDao = new UserDao(database);
        Optional<UserRecord> user = userDao.findByUsername("user1");
        assertTrue(user.isPresent());
        assertEquals(Role.USER, user.get().getRole());
        assertTrue(user.get().getPasswordHash().length() > 20);
    }
}
