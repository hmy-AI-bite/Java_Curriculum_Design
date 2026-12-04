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
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** 业务状态、权限、持久化和并发证明；所有操作只接触临时目录。 */
class CustomerServicesTest {
    @TempDir Path temp;
    BackendFixture f;
    long uid;
    @BeforeEach void setup() throws Exception { f = new BackendFixture(temp); uid = f.user.getId(); }
    private OrderDTO buy(ProductDTO p, int qty) throws Exception {
        return f.orders.create(uid, new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), qty))));
    }
    private RefundDTO apply(OrderDTO order) throws Exception {
        return f.refunds.apply(uid, new RefundRequest(order.getId(), "申请售后"));
    }
    private FileStore failingStore() throws IOException {
        return new FileStore(f.store.getPath().toString()) {
            @Override protected void replace(Path temporary) throws IOException { throw new IOException("模拟磁盘故障"); }
        };
    }

    @Test void cartUsesAbsoluteQuantityPersistsAndIsolatesUsers() throws Exception {
        ProductDTO p = f.product("商品", 123, 5);
        f.carts.set(uid, new OrderItemDTO(p.getId(), 2));
        f.carts.set(uid, new OrderItemDTO(p.getId(), 2));
        CartService restarted = new CartService(new FileStore(f.store.getPath().toString()));
        assertEquals(2, restarted.list(uid).get(0).getQuantity());
        assertTrue(restarted.list(f.other.getId()).isEmpty());
        assertEquals(5, f.products.get(p.getId()).getStock());
        assertTrue(f.carts.set(uid, new OrderItemDTO(p.getId(), 0)).isEmpty());
        f.carts.set(uid, new OrderItemDTO(p.getId(), 1));
        f.carts.clear(uid);
        assertTrue(f.carts.list(uid).isEmpty());
    }
    @Test void cartCheckoutUsesCurrentPriceAndCommitsAllChangesTogether() throws Exception {
        ProductDTO p = f.product("原商品", 100, 5);
        f.carts.set(uid, new OrderItemDTO(p.getId(), 2, "伪造", 1));
        f.products.save(new ProductDTO(p.getId(), "改名", null, null, null, 250, 5, "测试"));
        OrderDTO order = f.carts.checkout(uid);
        assertEquals(500, order.getTotalCents());
        assertEquals("改名", order.getItems().get(0).getProductName());
        assertEquals(3, f.products.get(p.getId()).getStock());
        assertTrue(f.carts.list(uid).isEmpty());
        assertThrows(AppException.class, () -> f.carts.checkout(uid));
        assertEquals(1, f.orders.list(uid).size());
    }
    @Test void checkoutStockFailureRollsBackEarlierLinesAndKeepsCart() throws Exception {
        ProductDTO a = f.product("A", 100, 2), b = f.product("B", 200, 2);
        f.carts.set(uid, new OrderItemDTO(a.getId(), 2));
        f.carts.set(uid, new OrderItemDTO(b.getId(), 2));
        f.products.save(new ProductDTO(b.getId(), "B", null, null, null, 200, 1, "测试"));
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertEquals(ErrorCode.STOCK_NOT_ENOUGH, assertThrows(AppException.class, () -> f.carts.checkout(uid)).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(2, f.carts.list(uid).size());
        assertEquals(2, f.products.get(a.getId()).getStock());
        assertTrue(f.orders.list(uid).isEmpty());
    }
    @Test void deletedProductRemainsVisibleAsUnavailableUntilRemoved() throws Exception {
        ProductDTO p = f.product("商品", 100, 2);
        f.carts.set(uid, new OrderItemDTO(p.getId(), 1));
        f.products.delete(p.getId());
        assertNull(f.carts.list(uid).get(0).getProduct());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class, () -> f.carts.checkout(uid)).getCode());
        assertTrue(f.carts.set(uid, new OrderItemDTO(p.getId(), 0)).isEmpty());
    }
    @Test void cartValidatesQuantityAndAccount() throws Exception {
        ProductDTO p = f.product("商品", 100, 1);
        assertThrows(AppException.class, () -> f.carts.set(uid, new OrderItemDTO(p.getId(), -1)));
        assertThrows(AppException.class, () -> f.carts.set(uid, new OrderItemDTO(p.getId(), 2)));
        assertThrows(AppException.class, () -> f.carts.set(uid, new OrderItemDTO(999, 1)));
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.carts.list(999)).getCode());
    }
    @Test void checkoutDiskFailureKeepsCartStockAndOrders() throws Exception {
        ProductDTO p = f.product("商品", 100, 2);
        f.carts.set(uid, new OrderItemDTO(p.getId(), 1));
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertEquals(ErrorCode.SERVER_ERROR, assertThrows(AppException.class, () -> new CartService(failingStore()).checkout(uid)).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(1, f.carts.list(uid).size());
        assertTrue(f.orders.list(uid).isEmpty());
    }
    @Test void concurrentCheckoutCreatesOnlyOneOrder() throws Exception {
        ProductDTO p = f.product("商品", 100, 2);
        f.carts.set(uid, new OrderItemDTO(p.getId(), 1));
        CartService second = new CartService(new FileStore(f.store.getPath().toString()));
        assertEquals(1, race(() -> f.carts.checkout(uid), () -> second.checkout(uid)));
        assertEquals(1, f.orders.list(uid).size());
        assertEquals(1, f.products.get(p.getId()).getStock());
    }
    @Test void refundUsesOrderSnapshotAndRestoresStockOnlyOnce() throws Exception {
        ProductDTO p = f.product("原商品", 199, 5);
        OrderDTO order = buy(p, 2);
        RefundDTO refund = apply(order);
        assertEquals(398, refund.getAmountCents());
        assertEquals("REFUND_PENDING", f.orders.list(uid).get(0).getStatus());
        assertThrows(AppException.class, () -> apply(order));
        f.products.save(new ProductDTO(p.getId(), "新名称", null, null, null, 999, 3, "测试"));
        RefundDTO result = f.refunds.review(f.admin.getId(), new RefundReviewRequest(refund.getId(), true, "退款通过"));
        assertEquals("APPROVED", result.getStatus());
        assertEquals(398, result.getAmountCents());
        assertEquals("REFUNDED", f.orders.list(uid).get(0).getStatus());
        assertEquals(5, f.products.get(p.getId()).getStock());
        assertEquals(999, f.products.get(p.getId()).getPriceCents());
        assertThrows(AppException.class, () -> f.refunds.review(f.admin.getId(), new RefundReviewRequest(refund.getId(), true, "重复通过")));
        assertThrows(AppException.class, () -> apply(order));
        assertEquals(5, f.products.get(p.getId()).getStock());
    }
    @Test void rejectedRefundKeepsStockAndAllowsNewApplication() throws Exception {
        ProductDTO p = f.product("商品", 100, 5);
        OrderDTO order = buy(p, 2);
        RefundDTO first = apply(order);
        f.refunds.review(f.admin.getId(), new RefundReviewRequest(first.getId(), false, "请补充原因"));
        assertEquals("CREATED", f.orders.list(uid).get(0).getStatus());
        assertEquals(3, f.products.get(p.getId()).getStock());
        RefundDTO next = apply(order);
        assertNotEquals(first.getId(), next.getId());
        f.refunds.review(f.admin.getId(), new RefundReviewRequest(next.getId(), true, "补充后通过"));
        assertEquals(2, f.refunds.list(uid, false).size());
        assertEquals(5, f.products.get(p.getId()).getStock());
    }
    @Test void refundsEnforceOwnershipAndAdministratorRole() throws Exception {
        OrderDTO order = buy(f.product("商品", 100, 3), 1);
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> f.refunds.apply(f.other.getId(), new RefundRequest(order.getId(), "越权"))).getCode());
        RefundDTO r = apply(order);
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class,
                () -> f.refunds.review(uid, new RefundReviewRequest(r.getId(), true, "越权"))).getCode());
        assertThrows(AppException.class, () -> f.refunds.list(uid, true));
        assertTrue(f.refunds.list(f.other.getId(), false).isEmpty());
        assertEquals(1, f.refunds.list(f.admin.getId(), true).size());
        assertThrows(AppException.class, () -> f.refunds.review(f.admin.getId(), new RefundReviewRequest(r.getId(), false, " ")));
    }
    @Test void concurrentRefundReviewRestoresInventoryOnce() throws Exception {
        ProductDTO p = f.product("商品", 100, 3);
        RefundDTO r = apply(buy(p, 1));
        RefundService second = new RefundService(new FileStore(f.store.getPath().toString()));
        RefundReviewRequest review = new RefundReviewRequest(r.getId(), true, "通过");
        assertEquals(1, race(() -> f.refunds.review(f.admin.getId(), review), () -> second.review(f.admin.getId(), review)));
        assertEquals(3, f.products.get(p.getId()).getStock());
    }
    @Test void refundInventoryOverflowRollsBackEveryLine() throws Exception {
        ProductDTO a = f.product("A", 100, 2), b = f.product("B", 100, 2);
        OrderDTO order = f.orders.create(uid, new CreateOrderRequest(Arrays.asList(new OrderItemDTO(a.getId(), 1), new OrderItemDTO(b.getId(), 1))));
        RefundDTO r = apply(order);
        f.products.save(new ProductDTO(b.getId(), "B", null, null, null, 100, Integer.MAX_VALUE, "测试"));
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertEquals(ErrorCode.VALIDATION, assertThrows(AppException.class,
                () -> f.refunds.review(f.admin.getId(), new RefundReviewRequest(r.getId(), true, "通过"))).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(1, f.products.get(a.getId()).getStock());
        assertEquals("PENDING", f.refunds.list(uid, false).get(0).getStatus());
    }
    @Test void refundDiskFailureLeavesPendingRecordAndStockUnchanged() throws Exception {
        ProductDTO p = f.product("商品", 100, 2);
        RefundDTO r = apply(buy(p, 1));
        byte[] before = Files.readAllBytes(f.store.getPath());
        RefundService service = new RefundService(failingStore());
        assertEquals(ErrorCode.SERVER_ERROR, assertThrows(AppException.class,
                () -> service.review(f.admin.getId(), new RefundReviewRequest(r.getId(), true, "通过"))).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
    }
    @Test void customerAndAdminCanConverseThenClosedTicketIsReadOnly() throws Exception {
        OrderDTO order = buy(f.product("商品", 100, 2), 1);
        TicketDTO ticket = f.support.open(uid, new OpenTicketRequest(order.getId(), "售后咨询", "如何申请售后？"));
        f.support.reply(f.admin.getId(), new TicketReplyRequest(ticket.getId(), "请在订单中提交原因"));
        TicketDTO replied = f.support.reply(uid, new TicketReplyRequest(ticket.getId(), "收到"));
        assertEquals(3, replied.getMessages().size());
        assertFalse(replied.getMessages().get(0).isAdmin());
        assertTrue(replied.getMessages().get(1).isAdmin());
        assertEquals(f.admin.getId(), replied.getMessages().get(1).getAuthorId());
        assertThrows(UnsupportedOperationException.class, () -> replied.getMessages().clear());
        assertEquals("CLOSED", f.support.close(uid, ticket.getId()).getStatus());
        assertEquals("CLOSED", f.support.close(f.admin.getId(), ticket.getId()).getStatus());
        assertThrows(AppException.class, () -> f.support.reply(uid, new TicketReplyRequest(ticket.getId(), "再次回复")));
        assertThrows(AppException.class, () -> f.support.reply(f.admin.getId(), new TicketReplyRequest(ticket.getId(), "再次回复")));
    }
    @Test void supportHidesOtherUsersOrdersAndConversations() throws Exception {
        OrderDTO order = buy(f.product("商品", 100, 2), 1);
        assertThrows(AppException.class, () -> f.support.open(f.other.getId(), new OpenTicketRequest(order.getId(), "标题", "内容")));
        TicketDTO ticket = f.support.open(uid, new OpenTicketRequest(0, "咨询", "内容"));
        assertTrue(f.support.list(f.other.getId(), false).isEmpty());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> f.support.reply(f.other.getId(), new TicketReplyRequest(ticket.getId(), "越权"))).getCode());
        assertThrows(AppException.class, () -> f.support.close(f.other.getId(), ticket.getId()));
        assertThrows(AppException.class, () -> f.support.list(uid, true));
        assertEquals(1, f.support.list(f.admin.getId(), true).size());
    }
    @Test void supportValidatesTextAndFailedWriteDoesNotPublishMessage() throws Exception {
        assertThrows(AppException.class, () -> f.support.open(uid, new OpenTicketRequest(0, " ", "内容")));
        assertThrows(AppException.class, () -> f.support.open(uid, new OpenTicketRequest(0, "标题", "x".repeat(1001))));
        TicketDTO ticket = f.support.open(uid, new OpenTicketRequest(0, "标题", "内容"));
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertThrows(AppException.class, () -> new SupportService(failingStore()).reply(f.admin.getId(), new TicketReplyRequest(ticket.getId(), "失败消息")));
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(1, f.support.list(uid, false).get(0).getMessages().size());
    }
    @Test void allNewRecordsSurviveReopeningAndIdsContinue() throws Exception {
        ProductDTO p = f.product("商品", 100, 5);
        RefundDTO refund = apply(buy(p, 1));
        TicketDTO ticket = f.support.open(uid, new OpenTicketRequest(refund.getOrderId(), "咨询", "内容"));
        f.support.reply(f.admin.getId(), new TicketReplyRequest(ticket.getId(), "答复"));
        f.carts.set(uid, new OrderItemDTO(p.getId(), 2));
        FileStore restarted = new FileStore(f.store.getPath().toString());
        assertEquals(2, new CartService(restarted).list(uid).get(0).getQuantity());
        assertEquals("PENDING", new RefundService(restarted).list(uid, false).get(0).getStatus());
        assertEquals(2, new SupportService(restarted).list(uid, false).get(0).getMessages().size());
        TicketDTO next = new SupportService(restarted).open(uid, new OpenTicketRequest(0, "新工单", "新消息"));
        assertTrue(next.getId() > ticket.getId());
    }
    @Test void preFeatureSnapshotCanBeReadAndExtendedWithoutLosingData() throws Exception {
        Path file = temp.resolve("old.bin");
        Files.copy(Paths.get("test/fixtures/store-before-commerce.bin"), file);
        FileStore old = new FileStore(file.toString());
        assertEquals(1, old.read(s -> s.getUsers().size()).intValue());
        assertEquals(100, old.read(s -> s.getOrders().get(1L).getTotalCents()).longValue());
        assertTrue(new CartService(old).list(1).isEmpty());
        new CartService(old).set(1, new OrderItemDTO(1, 1));
        assertEquals(2, new CartService(old).checkout(1).getId());
        assertEquals(2, old.read(s -> s.getOrders().size()).intValue());
        assertEquals("test-hash", old.read(s -> s.getUsers().get(1L).getPasswordHash()));
    }
    @FunctionalInterface interface Work { Object execute() throws Exception; }
    private int race(Work a, Work b) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (Work work : Arrays.asList(a, b)) results.add(pool.submit(() -> {
                start.await();
                try { work.execute(); return true; }
                catch (AppException expected) { assertEquals(ErrorCode.VALIDATION, expected.getCode()); return false; }
            }));
            start.countDown();
            int successes = 0;
            for (Future<Boolean> result : results) if (result.get(5, TimeUnit.SECONDS)) successes++;
            return successes;
        } finally { pool.shutdownNow(); assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); }
    }
}
