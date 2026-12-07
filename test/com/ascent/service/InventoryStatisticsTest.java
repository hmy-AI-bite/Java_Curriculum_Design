package com.ascent.service;

import com.ascent.BackendFixture;
import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InventoryStatisticsTest {
    @TempDir Path temp;
    BackendFixture f;
    long admin, uid;
    @BeforeEach void setup() throws Exception { f = new BackendFixture(temp); admin = f.admin.getId(); uid = f.user.getId(); }
    private OrderDTO buy(ProductDTO p, int qty) throws Exception {
        return f.orders.create(uid, new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), qty))));
    }
    private void refund(OrderDTO order) throws Exception {
        RefundDTO r = f.refunds.apply(uid, new RefundRequest(order.getId(), "申请"));
        f.refunds.review(admin, new RefundReviewRequest(r.getId(), true, "通过"));
    }
    private void date(OrderDTO order, String day) throws Exception {
        f.store.transact(s -> {
            s.getOrders().put(order.getId(), new OrderDTO(order.getId(), order.getUserId(), order.getTotalCents(),
                    order.getStatus(), day + " 12:00:00", order.getItems()));
            return null;
        });
    }
    @Test void defaultThresholdIncludesBoundaryAndSeparatesOutOfStock() throws Exception {
        ProductDTO normal = f.product("正常", 100, 11), low = f.product("临界", 100, 10), empty = f.product("缺货", 100, 0);
        List<StockAlertDTO> alerts = f.inventory.alerts(admin);
        assertEquals(2, alerts.size());
        assertEquals(empty.getId(), alerts.get(0).getProduct().getId());
        assertEquals("OUT_OF_STOCK", alerts.get(0).getLevel());
        assertEquals("LOW_STOCK", alerts.get(1).getLevel());
        assertEquals(low.getId(), alerts.get(1).getProduct().getId());
        assertEquals("NORMAL", f.inventory.get(admin, normal.getId()).getLevel());
        assertEquals(10, f.inventory.get(admin, normal.getId()).getThreshold());
    }
    @Test void customThresholdPersistsAndDoesNotChangeProductStock() throws Exception {
        ProductDTO p = f.product("商品", 100, 5);
        assertEquals("NORMAL", f.inventory.setThreshold(admin, new StockThresholdRequest(p.getId(), 0)).getLevel());
        assertEquals(5, f.products.get(p.getId()).getStock());
        InventoryService reopened = new InventoryService(new FileStore(f.store.getPath().toString()));
        assertEquals(0, reopened.get(admin, p.getId()).getThreshold());
        assertTrue(reopened.alerts(admin).isEmpty());
        f.products.save(new ProductDTO(p.getId(), "商品", null, null, null, 100, 0, "测试"));
        assertEquals("OUT_OF_STOCK", reopened.alerts(admin).get(0).getLevel());
    }
    @Test void checkoutAndRefundRefreshAlertsWithoutStaleRecords() throws Exception {
        ProductDTO p = f.product("商品", 100, 11);
        assertTrue(f.inventory.alerts(admin).isEmpty());
        f.carts.set(uid, new OrderItemDTO(p.getId(), 2));
        OrderDTO order = f.carts.checkout(uid);
        assertEquals(9, f.inventory.alerts(admin).get(0).getProduct().getStock());
        refund(order);
        assertTrue(f.inventory.alerts(admin).isEmpty());
        assertEquals(11, f.inventory.get(admin, p.getId()).getProduct().getStock());
    }
    @Test void inventoryRejectsInvalidInputsAndOrdinaryUsers() throws Exception {
        ProductDTO p = f.product("商品", 100, 5);
        assertThrows(AppException.class, () -> f.inventory.setThreshold(admin, new StockThresholdRequest(p.getId(), -1)));
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> f.inventory.setThreshold(admin, new StockThresholdRequest(999, 10))).getCode());
        assertThrows(AppException.class, () -> f.inventory.get(admin, 0));
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.inventory.alerts(uid)).getCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.inventory.get(uid, p.getId())).getCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class,
                () -> f.inventory.setThreshold(uid, new StockThresholdRequest(p.getId(), 1))).getCode());
    }
    @Test void failedThresholdWriteKeepsExistingSettingAndSnapshot() throws Exception {
        ProductDTO p = f.product("商品", 100, 5);
        f.inventory.setThreshold(admin, new StockThresholdRequest(p.getId(), 3));
        FileStore failing = new FileStore(f.store.getPath().toString()) {
            @Override protected void replace(Path temporary) throws IOException { throw new IOException("模拟磁盘故障"); }
        };
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertEquals(ErrorCode.SERVER_ERROR, assertThrows(AppException.class,
                () -> new InventoryService(failing).setThreshold(admin, new StockThresholdRequest(p.getId(), 9))).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(3, f.inventory.get(admin, p.getId()).getThreshold());
    }
    @Test void productDeletionCleansThresholdAndDoesNotReuseProductId() throws Exception {
        ProductDTO p = f.product("商品", 100, 5);
        f.inventory.setThreshold(admin, new StockThresholdRequest(p.getId(), 3));
        f.products.delete(p.getId());
        assertTrue(f.store.read(s -> s.getStockThresholds().isEmpty()).booleanValue());
        ProductDTO next = f.product("新商品", 100, 5);
        assertTrue(next.getId() > p.getId());
        assertEquals(10, f.inventory.get(admin, next.getId()).getThreshold());
    }
    @Test void emptyStatisticsAreReadOnlyAndReturnStableZeroValues() throws Exception {
        f.product("商品", 100, 2);
        byte[] before = Files.readAllBytes(f.store.getPath());
        Path backup = f.store.getPath().resolveSibling("backend.bin.bak");
        byte[] priorBackup = Files.readAllBytes(backup);
        StatisticsDTO stats = f.statistics.summarize(admin, null);
        assertEquals(0, stats.getOrderCount());
        assertEquals(0, stats.getOrderAmountCents());
        assertEquals(0, stats.getNetOrderAmountCents());
        assertEquals(3, stats.getUserCount());
        assertEquals(1, stats.getProductCount());
        assertEquals(1, stats.getLowStockCount());
        assertEquals(Long.valueOf(0), stats.getStatusCounts().get("SHIPPED"));
        assertTrue(stats.getTopProducts().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> stats.getStatusCounts().clear());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertArrayEquals(priorBackup, Files.readAllBytes(backup));
    }
    @Test void statisticsUseSnapshotPricesAndDeductOnlyApprovedRefunds() throws Exception {
        ProductDTO a = f.product("A", 199, 10), b = f.product("B", 350, 10);
        OrderDTO first = buy(a, 2);
        buy(b, 1); buy(a, 1);
        refund(first);
        f.products.save(new ProductDTO(a.getId(), "A改名", null, null, null, 999, 9, "测试"));
        StatisticsDTO stats = f.statistics.summarize(admin, null);
        assertEquals(3, stats.getOrderCount());
        assertEquals(947, stats.getOrderAmountCents());
        assertEquals(1, stats.getRefundedOrderCount());
        assertEquals(398, stats.getRefundAmountCents());
        assertEquals(549, stats.getNetOrderAmountCents());
        assertEquals(4, stats.getOrderedQuantity());
        assertEquals(2, stats.getNetQuantity());
        assertEquals(b.getId(), stats.getTopProducts().get(0).getProductId());
        ProductSalesDTO aSales = stats.getTopProducts().get(1);
        assertEquals("A改名", aSales.getProductName());
        assertEquals(3, aSales.getOrderedQuantity());
        assertEquals(2, aSales.getRefundedQuantity());
        assertEquals(199, aSales.getNetAmountCents());
    }
    @Test void dateRangeIsInclusiveAndRefundsFollowOriginalOrderCohort() throws Exception {
        ProductDTO p = f.product("商品", 100, 10);
        OrderDTO before = buy(p, 1), start = buy(p, 2), end = buy(p, 3), after = buy(p, 1);
        date(before, "2026-11-30"); date(start, "2026-12-01"); date(end, "2026-12-02"); date(after, "2026-12-03");
        // 审核实际发生在范围外，仍按原订单创建日期归入该群组。
        refund(start);
        StatisticsDTO stats = f.statistics.summarize(admin, new StatisticsQuery("2026-12-01", "2026-12-02", 10));
        assertEquals(2, stats.getOrderCount());
        assertEquals(500, stats.getOrderAmountCents());
        assertEquals(200, stats.getRefundAmountCents());
        assertEquals(300, stats.getNetOrderAmountCents());
        assertEquals(3, f.statistics.summarize(admin, new StatisticsQuery("2026-12-01", null, 10)).getOrderCount());
        assertEquals(1, f.statistics.summarize(admin, new StatisticsQuery(null, "2026-11-30", 10)).getOrderCount());
        assertEquals(0, f.statistics.summarize(admin, new StatisticsQuery("2027-01-01", null, 10)).getOrderCount());
    }
    @Test void pendingAndRejectedRefundsDoNotReduceNetOrderAmounts() throws Exception {
        OrderDTO order = buy(f.product("商品", 500, 5), 2);
        RefundDTO r = f.refunds.apply(uid, new RefundRequest(order.getId(), "申请"));
        StatisticsDTO pending = f.statistics.summarize(admin, null);
        assertEquals(1000, pending.getNetOrderAmountCents());
        assertEquals(0, pending.getRefundAmountCents());
        assertEquals(Long.valueOf(1), pending.getStatusCounts().get("REFUND_PENDING"));
        f.refunds.review(admin, new RefundReviewRequest(r.getId(), false, "拒绝"));
        assertEquals(1000, f.statistics.summarize(admin, null).getNetOrderAmountCents());
        refund(order);
        assertEquals(0, f.statistics.summarize(admin, null).getNetOrderAmountCents());
    }
    @Test void rankingTieBreakAndLimitDoNotChangeSummaryTotals() throws Exception {
        ProductDTO first = f.product("先创建", 100, 2), second = f.product("后创建", 100, 2);
        buy(second, 1); buy(first, 1);
        StatisticsDTO stats = f.statistics.summarize(admin, new StatisticsQuery(null, null, 1));
        assertEquals(2, stats.getOrderCount());
        assertEquals(200, stats.getOrderAmountCents());
        assertEquals(1, stats.getTopProducts().size());
        assertEquals(first.getId(), stats.getTopProducts().get(0).getProductId());
    }
    @Test void statisticsValidateDatesLimitAndAdministratorRole() throws Exception {
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.statistics.summarize(uid, null)).getCode());
        for (StatisticsQuery query : Arrays.asList(new StatisticsQuery("2026-02-30", null, 10),
                new StatisticsQuery("2026-12-02", "2026-12-01", 10), new StatisticsQuery(null, null, 0),
                new StatisticsQuery(null, null, 51), new StatisticsQuery("bad", null, 10)))
            assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class, () -> f.statistics.summarize(admin, query)).getCode());
    }
    @Test void statisticsOverflowReturnsErrorWithoutMutatingFile() throws Exception {
        ProductDTO p = f.product("极大金额", Long.MAX_VALUE, 2);
        buy(p, 1); buy(p, 1);
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class, () -> f.statistics.summarize(admin, null)).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
    }
    @Test void earlierFileGetsEmptyThresholdMapWithoutLosingOrdersOrCart() throws Exception {
        Path file = temp.resolve("earlier.bin"); Files.copy(Paths.get("test/fixtures/store-before-priority.bin"), file);
        FileStore old = new FileStore(file.toString());
        assertTrue(old.read(s -> s.getStockThresholds().isEmpty()).booleanValue());
        old.transact(s -> { s.getStockThresholds().put(1L, 0); return null; });
        assertEquals(1, new CartService(old).list(1).size());
        assertEquals(1, old.read(s -> s.getOrders().size()).intValue());
        assertEquals(Integer.valueOf(0), old.read(s -> s.getStockThresholds().get(1L)));
    }
}
