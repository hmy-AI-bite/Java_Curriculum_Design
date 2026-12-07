package com.ascent.store;

import com.ascent.common.Role;
import com.ascent.common.dto.ProductDTO;
import com.ascent.dao.ProductDao;
import com.ascent.dao.UserDao;
import com.ascent.dao.UserRecord;
import com.ascent.service.PasswordUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

class LegacyTextImporterTest {
    @TempDir Path temp;
    private Path text(String name, String... rows) throws IOException {
        return Files.write(temp.resolve(name), Arrays.asList(rows), StandardCharsets.UTF_8);
    }
    @Test void importsUtf8SpecsPricesAndHashedPasswords() throws Exception {
        FileStore store = new FileStore(temp.resolve("store.bin").toString());
        new LegacyTextImporter(store, text("product.db", "中文药,cas,ss.jpg,C,1100,280g,西药"),
                text("user.db", "user1,1,0")).importIfNeeded();
        ProductDTO p = new ProductDao(store).list(null).get(0);
        assertEquals("中文药", p.getName());
        assertEquals(110000, p.getPriceCents());
        assertEquals(280, p.getStock());
        assertEquals("280g", p.getSpec());
        UserRecord u = new UserDao(store).findByUsername("user1").get();
        assertEquals(Role.USER, u.getRole());
        assertNotEquals("1", u.getPasswordHash());
        assertTrue(PasswordUtil.verify("1", u.getSalt(), u.getPasswordHash()));
    }
    @Test void acceptsEmptyOptionalProductColumns() throws Exception {
        FileStore store = new FileStore(temp.resolve("store.bin").toString());
        new LegacyTextImporter(store, text("product.db", "药品,,,,12.34,10盒,西药"), null).importIfNeeded();
        ProductDTO p = new ProductDao(store).list(null).get(0);
        assertEquals("", p.getCas()); assertEquals("", p.getImage()); assertEquals("", p.getFormula());
        assertEquals(1234, p.getPriceCents()); assertEquals("10盒", p.getSpec());
    }
    @Test void malformedUserRowDoesNotExposePasswordOrPublishPartialData() throws Exception {
        FileStore store = new FileStore(temp.resolve("store.bin").toString());
        IOException error = assertThrows(IOException.class, () -> new LegacyTextImporter(store, null,
                text("user.db", "valid,secret123,0", "broken,sensitive-password,0,extra")).importIfNeeded());
        assertTrue(error.getMessage().contains("2"));
        assertFalse(error.getMessage().contains("sensitive-password"));
        assertEquals(0, new UserDao(store).count());
    }
    @Test void importIsOnceOnlyEvenAfterAllProductsAreDeleted() throws Exception {
        FileStore store = new FileStore(temp.resolve("store.bin").toString());
        Path products = text("product.db", "药品,,,,1,10盒,西药");
        LegacyTextImporter importer = new LegacyTextImporter(store, products, null);
        importer.importIfNeeded();
        new ProductDao(store).delete(1);
        importer.importIfNeeded();
        assertTrue(new ProductDao(new FileStore(store.getPath().toString())).list(null).isEmpty());
    }
    @Test void badProductRollsBackUsersAndCanBeRetriedAfterCorrection() throws Exception {
        FileStore store = new FileStore(temp.resolve("store.bin").toString());
        Path products = text("product.db", "药品,,,,1,无库存,西药");
        Path users = text("user.db", "user1,1,0");
        LegacyTextImporter importer = new LegacyTextImporter(store, products, users);
        assertThrows(IOException.class, importer::importIfNeeded);
        assertEquals(0, new UserDao(store).count());
        text("product.db", "药品,,,,1,10盒,西药");
        importer.importIfNeeded();
        assertEquals(1, new UserDao(store).count());
        assertEquals(1, new ProductDao(store).list(null).size());
    }
}
