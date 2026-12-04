package com.ascent.store;

import com.ascent.BackendFixture;
import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.Role;
import com.ascent.common.dto.*;
import com.ascent.dao.*;
import com.ascent.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Arrays;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class FileStoreTest {
    @TempDir Path temp;
    @Test void restartPreservesLoginOrderStockAndPriceSnapshot() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO p = f.product("中文药", 199, 5);
        OrderDTO order = f.orders.create(f.user.getId(), new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 2))));
        FileStore reopened = new FileStore(f.store.getPath().toString());
        assertEquals(f.user.getId(), new AuthService(new UserDao(reopened)).login(new LoginRequest("alice", "secret123")).getId());
        assertEquals(3, new ProductDao(reopened).find(p.getId()).get().getStock());
        OrderDTO saved = new OrderDao(reopened).listByUser(f.user.getId()).get(0);
        assertEquals(order.getId(), saved.getId()); assertEquals(398, saved.getTotalCents());
        assertEquals("中文药", saved.getItems().get(0).getProductName());
        assertEquals(199, saved.getItems().get(0).getUnitPriceCents());
    }
    @Test void deletionDoesNotReuseIdsAfterRestart() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO p = f.product("旧商品", 1, 1);
        f.products.delete(p.getId());
        ProductDTO next = new ProductService(new ProductDao(new FileStore(f.store.getPath().toString())))
                .save(new ProductDTO(0, "新商品", null, null, null, 1, 1, null));
        assertTrue(next.getId() > p.getId());
    }
    @Test void corruptedFileIsNotOverwrittenOrSilentlyReset() throws Exception {
        Path path = temp.resolve("bad.bin");
        byte[] bad = {1, 2, 3, 4}; Files.write(path, bad);
        FileStore store = new FileStore(path.toString());
        assertThrows(IOException.class, () -> store.read(state -> state.getUsers().size()));
        assertThrows(IOException.class, () -> store.transact(state -> null));
        assertArrayEquals(bad, Files.readAllBytes(path));
    }
    @Test void callbackFailureLeavesOriginalFileUntouched() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertThrows(IOException.class, () -> f.store.transact(state -> {
            state.getUsers().clear(); throw new IOException("模拟修改中断");
        }));
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(3, new UserDao(f.store).count());
    }
    @Test void lastCompleteSnapshotIsBackedUp() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        byte[] before = Files.readAllBytes(f.store.getPath());
        f.product("药", 1, 1);
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath().resolveSibling("backend.bin.bak")));
    }
    @Test void concurrentDuplicateRegistrationHasOneWinner() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> attempt = () -> {
            assertTrue(start.await(5, TimeUnit.SECONDS));
            try {
                new AuthService(new UserDao(new FileStore(f.store.getPath().toString())))
                        .register(new RegisterRequest("sameuser", "secret123"));
                return ErrorCode.OK;
            } catch (AppException e) { return e.getCode(); }
        };
        try {
            Future<Integer> a = pool.submit(attempt), b = pool.submit(attempt); start.countDown();
            java.util.List<Integer> results = Arrays.asList(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertEquals(1, Collections.frequency(results, ErrorCode.OK));
            assertEquals(1, Collections.frequency(results, ErrorCode.VALIDATION));
        } finally { start.countDown(); pool.shutdownNow(); assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); }
        assertEquals(4, new UserDao(f.store).count());
    }
}
