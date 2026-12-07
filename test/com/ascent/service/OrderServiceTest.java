package com.ascent.service;

import com.ascent.BackendFixture;
import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.io.IOException;
import java.nio.file.Files;
import com.ascent.store.FileStore;
import com.ascent.dao.OrderDao;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class OrderServiceTest {
    @TempDir Path temp;
    private BackendFixture f;

    @BeforeEach void setUp() throws Exception {
        f = new BackendFixture(temp);
    }

    private OrderDTO buy(OrderItemDTO... items) throws AppException {
        return f.orders.create(f.user.getId(), new CreateOrderRequest(Arrays.asList(items)));
    }

    private long orderCount() throws Exception {
        return f.store.read(state -> (long) state.getOrders().size());
    }

    private long itemCount() throws Exception {
        return f.store.read(state -> state.getOrders().values().stream().mapToLong(o -> o.getItems().size()).sum());
    }

    @Test void createsOrderAndStoresServerPriceSnapshot() throws Exception {
        ProductDTO p = f.product("药一", 1999, 10);
        ProductDTO q = f.product("药二", 250, 5);
        OrderDTO order = buy(new OrderItemDTO(p.getId(), 2), new OrderItemDTO(q.getId(), 3));
        assertEquals(4748, order.getTotalCents());
        assertEquals(f.user.getId(), order.getUserId());
        assertEquals("CREATED", order.getStatus());
        assertNotNull(order.getCreatedAt());
        assertEquals(8, f.products.get(p.getId()).getStock());
        assertEquals(2, f.products.get(q.getId()).getStock());
        assertEquals(2, itemCount());
        f.products.save(new ProductDTO(p.getId(), "改名", null, null, null, 1, 8, "西药"));
        assertEquals(1999, f.orders.list(f.user.getId()).get(0).getItems().get(0).getUnitPriceCents());
        assertEquals(4748, f.orders.list(f.user.getId()).get(0).getTotalCents());
    }

    @Test void mergesDuplicateProductLines() throws Exception {
        ProductDTO p = f.product("药", 100, 5);
        OrderDTO order = buy(new OrderItemDTO(p.getId(), 2), new OrderItemDTO(p.getId(), 3));
        assertEquals(1, order.getItems().size());
        assertEquals(5, order.getItems().get(0).getQuantity());
        assertEquals(500, order.getTotalCents());
        assertEquals(0, f.products.get(p.getId()).getStock());
    }

    @Test void insufficientStockRollsBackEarlierDeductions() throws Exception {
        ProductDTO p = f.product("充足", 100, 10);
        ProductDTO q = f.product("不足", 100, 1);
        assertEquals(ErrorCode.STOCK_NOT_ENOUGH, assertThrows(AppException.class,
                () -> buy(new OrderItemDTO(p.getId(), 2), new OrderItemDTO(q.getId(), 2))).getCode());
        assertEquals(10, f.products.get(p.getId()).getStock());
        assertEquals(1, f.products.get(q.getId()).getStock());
        assertEquals(0, orderCount());
        assertEquals(0, itemCount());
    }

    @Test void missingProductRollsBackEarlierDeductions() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> buy(new OrderItemDTO(p.getId(), 2), new OrderItemDTO(999, 1))).getCode());
        assertEquals(10, f.products.get(p.getId()).getStock());
        assertTrue(f.orders.list(f.user.getId()).isEmpty());
    }

    @Test void rejectsEmptyNullAndNonPositiveItems() throws Exception {
        CreateOrderRequest[] invalid = {null, new CreateOrderRequest(null),
                new CreateOrderRequest(Collections.emptyList()),
                new CreateOrderRequest(Collections.singletonList(null)),
                new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(0, 1))),
                new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(1, 0))),
                new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(1, -1)))};
        for (CreateOrderRequest request : invalid) {
            assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class,
                    () -> f.orders.create(f.user.getId(), request)).getCode());
        }
        assertEquals(0, orderCount());
    }

    @Test void rejectsQuantityOverflow() throws Exception {
        ProductDTO p = f.product("药", 1, Integer.MAX_VALUE);
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class,
                () -> buy(new OrderItemDTO(p.getId(), Integer.MAX_VALUE), new OrderItemDTO(p.getId(), 1))).getCode());
        assertEquals(Integer.MAX_VALUE, f.products.get(p.getId()).getStock());
    }

    @Test void amountOverflowRollsBackStock() throws Exception {
        ProductDTO p = f.product("先扣库存", 1, 10);
        ProductDTO q = f.product("大金额", Long.MAX_VALUE, 2);
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class,
                () -> buy(new OrderItemDTO(p.getId(), 1), new OrderItemDTO(q.getId(), 2))).getCode());
        assertEquals(10, f.products.get(p.getId()).getStock());
        assertEquals(2, f.products.get(q.getId()).getStock());
        assertEquals(0, orderCount());
    }

    @Test void fileWriteFailureRollsBackOrderAndStock() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        byte[] before = Files.readAllBytes(f.store.getPath());
        FileStore failing = new FileStore(f.store.getPath().toString()) {
            @Override protected void replace(Path temporary) throws IOException {
                throw new IOException("模拟写入失败");
            }
        };
        OrderService service = new OrderService(new OrderDao(failing));
        assertEquals(ErrorCode.SERVER_ERROR, assertThrows(AppException.class,
                () -> service.create(f.user.getId(), new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 1))))).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(10, f.products.get(p.getId()).getStock());
        assertEquals(0, orderCount());
        assertEquals(0, itemCount());
    }

    @Test void historyIsIsolatedAndNewestFirst() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        OrderDTO first = buy(new OrderItemDTO(p.getId(), 1));
        OrderDTO second = buy(new OrderItemDTO(p.getId(), 2));
        f.orders.create(f.other.getId(), new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 3))));
        List<OrderDTO> history = f.orders.list(f.user.getId());
        assertEquals(2, history.size());
        assertEquals(second.getId(), history.get(0).getId());
        assertEquals(first.getId(), history.get(1).getId());
        assertEquals(2, history.get(0).getItems().get(0).getQuantity());
        assertEquals(1, f.orders.list(f.other.getId()).size());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.orders.list(0)).getCode());
    }

    @Test void twoStoreInstancesCompeteForLastUnitWithoutOverselling() throws Exception {
        ProductDTO p = f.product("最后一件", 100, 1);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Integer> attempt = () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new AssertionError("未开始并发下单");
            try {
                new OrderService(new OrderDao(new FileStore(f.store.getPath().toString())))
                        .create(f.user.getId(), new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 1))));
                return ErrorCode.OK;
            } catch (AppException e) {
                return e.getCode();
            }
        };
        try {
            Future<Integer> a = pool.submit(attempt);
            Future<Integer> b = pool.submit(attempt);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            List<Integer> results = Arrays.asList(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertEquals(1, Collections.frequency(results, ErrorCode.OK));
            assertEquals(1, Collections.frequency(results, ErrorCode.STOCK_NOT_ENOUGH));
        } finally {
            start.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
        assertEquals(0, f.products.get(p.getId()).getStock());
        assertEquals(1, orderCount());
        assertEquals(1, itemCount());
    }

    @Test void purchasedProductCannotBeDeleted() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        buy(new OrderItemDTO(p.getId(), 1));
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class,
                () -> f.products.delete(p.getId())).getCode());
        assertEquals(p.getId(), f.products.get(p.getId()).getId());
        assertEquals(1, f.orders.list(f.user.getId()).size());
    }
}
