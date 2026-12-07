package com.ascent.service;

import com.ascent.BackendFixture;
import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.*;
import com.ascent.store.FileStore;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class FulfillmentReviewTest {
    @TempDir Path temp;
    BackendFixture f;
    ProductDTO product;
    long uid;
    @BeforeEach void setup() throws Exception {
        f = new BackendFixture(temp); uid = f.user.getId(); product = f.product("测试商品", 199, 20);
    }
    private OrderDTO buy(long userId) throws Exception {
        return f.orders.create(userId, new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(product.getId(), 1))));
    }
    private OrderDTO complete(long userId) throws Exception {
        OrderDTO order = buy(userId);
        f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "演示物流", "TEST-" + order.getId()));
        return f.fulfillment.receive(userId, order.getId()).getOrder();
    }
    private FileStore failing() throws Exception {
        return new FileStore(f.store.getPath().toString()) {
            @Override protected void replace(Path temporary) throws IOException { throw new IOException("模拟写入失败"); }
        };
    }
    @Test void shippingAndReceiptKeepConsistentHistoryAndDoNotChangeStockAgain() throws Exception {
        OrderDTO order = buy(uid);
        assertEquals(1, f.fulfillment.detail(uid, order.getId()).getEvents().size());
        assertThrows(AppException.class, () -> f.fulfillment.receive(uid, order.getId()));
        OrderDetailDTO shipped = f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "  物流  ", "  NO-1  "));
        assertEquals("SHIPPED", shipped.getOrder().getStatus());
        assertEquals("物流", shipped.getFulfillment().getCarrier());
        assertEquals("NO-1", shipped.getFulfillment().getTrackingNumber());
        assertNull(shipped.getFulfillment().getReceivedAt());
        assertThrows(AppException.class, () -> f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "NO-2")));
        OrderDetailDTO completed = f.fulfillment.receive(uid, order.getId());
        assertEquals("COMPLETED", completed.getOrder().getStatus());
        assertNotNull(completed.getFulfillment().getReceivedAt());
        assertEquals(3, completed.getEvents().size());
        assertEquals("SHIPPED", completed.getEvents().get(2).getFromStatus());
        assertThrows(UnsupportedOperationException.class, () -> completed.getEvents().clear());
        assertThrows(AppException.class, () -> f.fulfillment.receive(uid, order.getId()));
        assertEquals(19, f.products.get(product.getId()).getStock());
    }
    @Test void fulfillmentChecksOwnershipRoleAndInput() throws Exception {
        OrderDTO order = buy(uid);
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.fulfillment.listAll(uid)).getCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(AppException.class, () -> f.fulfillment.ship(uid,
                new ShipOrderRequest(order.getId(), "物流", "NO"))).getCode());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> f.fulfillment.detail(f.other.getId(), order.getId())).getCode());
        assertEquals(1, f.fulfillment.listAll(f.admin.getId()).size());
        assertNotNull(f.fulfillment.detail(f.admin.getId(), order.getId()));
        assertThrows(AppException.class, () -> f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), " ", "NO")));
        assertThrows(AppException.class, () -> f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "x".repeat(81))));
        f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "NO"));
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class,
                () -> f.fulfillment.receive(f.other.getId(), order.getId())).getCode());
    }
    @Test void refundRejectionRestoresShippedStateAndAllowsReceipt() throws Exception {
        OrderDTO order = buy(uid);
        f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "NO"));
        RefundDTO refund = f.refunds.apply(uid, new RefundRequest(order.getId(), "申请"));
        assertEquals("SHIPPED", refund.getPreviousOrderStatus());
        assertThrows(AppException.class, () -> f.fulfillment.receive(uid, order.getId()));
        f.refunds.review(f.admin.getId(), new RefundReviewRequest(refund.getId(), false, "暂不通过"));
        assertEquals("SHIPPED", f.fulfillment.detail(uid, order.getId()).getOrder().getStatus());
        assertEquals("COMPLETED", f.fulfillment.receive(uid, order.getId()).getOrder().getStatus());
        assertEquals(5, f.fulfillment.detail(uid, order.getId()).getEvents().size());
    }
    @Test void pendingRefundBlocksShippingAndApprovedRefundCannotShip() throws Exception {
        OrderDTO order = buy(uid);
        RefundDTO refund = f.refunds.apply(uid, new RefundRequest(order.getId(), "申请"));
        ShipOrderRequest ship = new ShipOrderRequest(order.getId(), "物流", "NO");
        assertThrows(AppException.class, () -> f.fulfillment.ship(f.admin.getId(), ship));
        f.refunds.review(f.admin.getId(), new RefundReviewRequest(refund.getId(), true, "通过"));
        assertThrows(AppException.class, () -> f.fulfillment.ship(f.admin.getId(), ship));
        assertEquals(20, f.products.get(product.getId()).getStock());
    }
    @Test void failedShippingAndReceiptKeepFileAndHistoryUnchanged() throws Exception {
        OrderDTO order = buy(uid);
        byte[] before = Files.readAllBytes(f.store.getPath());
        FulfillmentService service = new FulfillmentService(failing());
        assertEquals(ErrorCode.SERVER_ERROR, assertThrows(AppException.class,
                () -> service.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "NO"))).getCode());
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "NO"));
        before = Files.readAllBytes(f.store.getPath());
        assertThrows(AppException.class, () -> service.receive(uid, order.getId()));
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
    }
    @Test void onlyOwnerOfCompletedOrderCanReviewPurchasedProduct() throws Exception {
        OrderDTO order = buy(uid);
        ReviewRequest request = new ReviewRequest(order.getId(), product.getId(), 5, "满意");
        assertThrows(AppException.class, () -> f.reviews.save(uid, request));
        f.fulfillment.ship(f.admin.getId(), new ShipOrderRequest(order.getId(), "物流", "NO"));
        assertThrows(AppException.class, () -> f.reviews.save(uid, request));
        f.fulfillment.receive(uid, order.getId());
        assertEquals(ErrorCode.NOT_FOUND, assertThrows(AppException.class, () -> f.reviews.save(f.other.getId(), request)).getCode());
        ProductDTO other = f.product("其他商品", 100, 1);
        assertThrows(AppException.class, () -> f.reviews.save(uid, new ReviewRequest(order.getId(), other.getId(), 5, "未购买")));
        assertEquals(5, f.reviews.save(uid, request).getRating());
        assertTrue(f.reviews.mine(f.other.getId()).isEmpty());
    }
    @Test void editingAndAdminReplyPreserveOneRecordAndUserScore() throws Exception {
        OrderDTO order = complete(uid);
        ReviewDTO first = f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), 2, "原评价"));
        assertThrows(AppException.class, () -> f.reviews.reply(uid, new ReviewReplyRequest(first.getId(), "越权")));
        f.reviews.reply(f.admin.getId(), new ReviewReplyRequest(first.getId(), "我们会改进"));
        ReviewDTO edited = f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), 4, "修改评价"));
        assertEquals(first.getId(), edited.getId());
        assertEquals(first.getCreatedAt(), edited.getCreatedAt());
        assertEquals("我们会改进", edited.getAdminReply());
        assertEquals(1, f.reviews.mine(uid).size());
        ReviewDTO reply = f.reviews.reply(f.admin.getId(), new ReviewReplyRequest(first.getId(), "谢谢反馈"));
        assertEquals(4, reply.getRating());
        assertEquals("修改评价", reply.getContent());
    }
    @Test void publicRatingsUseAllReviewsWhilePagesAndStarsFilterRows() throws Exception {
        for (int rating : new int[]{5, 4, 1}) {
            OrderDTO order = complete(uid);
            f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), rating, "评价"));
        }
        ReviewPageDTO page = f.reviews.list(new ReviewQuery(product.getId(), 5, 1, 1));
        assertEquals(3, page.getReviewCount());
        assertEquals(new BigDecimal("3.33"), page.getAverageRating());
        assertEquals(1, page.getMatchedCount());
        assertEquals(5, page.getRows().get(0).getRating());
        assertEquals(Long.valueOf(1), page.getRatingCounts().get(1));
        assertEquals(Long.valueOf(0), page.getRatingCounts().get(2));
        assertEquals("a***", page.getRows().get(0).getAuthorName());
        for (java.lang.reflect.Field field : ProductReviewDTO.class.getDeclaredFields())
            assertFalse(Arrays.asList("userId", "orderId", "username").contains(field.getName()));
        assertEquals(1, f.reviews.list(new ReviewQuery(product.getId(), 0, 2, 2)).getRows().size());
        assertTrue(f.reviews.list(new ReviewQuery(product.getId(), 0, Integer.MAX_VALUE, 50)).getRows().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> page.getRatingCounts().clear());
    }
    @Test void completedOrderRefundKeepsReviewButBlocksEditsUntilRejection() throws Exception {
        OrderDTO order = complete(uid);
        ReviewRequest request = new ReviewRequest(order.getId(), product.getId(), 2, "不满意");
        f.reviews.save(uid, request);
        RefundDTO refund = f.refunds.apply(uid, new RefundRequest(order.getId(), "售后"));
        assertThrows(AppException.class, () -> f.reviews.save(uid, request));
        f.refunds.review(f.admin.getId(), new RefundReviewRequest(refund.getId(), false, "补充说明"));
        assertEquals("COMPLETED", f.orders.list(uid).get(0).getStatus());
        f.reviews.save(uid, request);
        refund = f.refunds.apply(uid, new RefundRequest(order.getId(), "补充后再申请"));
        f.refunds.review(f.admin.getId(), new RefundReviewRequest(refund.getId(), true, "通过"));
        ReviewPageDTO page = f.reviews.list(new ReviewQuery(product.getId(), 0, 1, 10));
        assertEquals(1, page.getReviewCount());
        assertTrue(page.getRows().get(0).isRefunded());
        assertThrows(AppException.class, () -> f.reviews.save(uid, request));
    }
    @Test void reviewValidationAndEmptySummaryAreStable() throws Exception {
        OrderDTO order = complete(uid);
        for (int rating : new int[]{0, 6}) assertThrows(AppException.class,
                () -> f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), rating, "评价")));
        assertThrows(AppException.class, () -> f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), 5, " ")));
        assertThrows(AppException.class, () -> f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), 5, "x".repeat(501))));
        assertThrows(AppException.class, () -> f.reviews.list(new ReviewQuery(product.getId(), 0, 0, 10)));
        assertThrows(AppException.class, () -> f.reviews.list(new ReviewQuery(product.getId(), 0, 1, 51)));
        ReviewPageDTO page = f.reviews.list(new ReviewQuery(product.getId(), 0, 1, 10));
        assertEquals(new BigDecimal("0.00"), page.getAverageRating());
        assertEquals(0, page.getReviewCount());
    }
    @Test void failedReviewSaveDoesNotPublishRating() throws Exception {
        OrderDTO order = complete(uid);
        byte[] before = Files.readAllBytes(f.store.getPath());
        assertThrows(AppException.class, () -> new ReviewService(failing()).save(uid,
                new ReviewRequest(order.getId(), product.getId(), 5, "评价")));
        assertArrayEquals(before, Files.readAllBytes(f.store.getPath()));
        assertEquals(0, f.reviews.list(new ReviewQuery(product.getId(), 0, 1, 10)).getReviewCount());
    }
    @Test void concurrentUpsertDoesNotDuplicateOrderProductReview() throws Exception {
        OrderDTO order = complete(uid);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        ReviewService second = new ReviewService(new FileStore(f.store.getPath().toString()));
        try {
            List<Future<ReviewDTO>> results = new ArrayList<>();
            for (ReviewService service : Arrays.asList(f.reviews, second)) results.add(pool.submit(() -> {
                start.await(); return service.save(uid, new ReviewRequest(order.getId(), product.getId(), 5, "评价"));
            }));
            start.countDown();
            assertEquals(results.get(0).get(5, TimeUnit.SECONDS).getId(), results.get(1).get(5, TimeUnit.SECONDS).getId());
            assertEquals(1, f.reviews.mine(uid).size());
        } finally { pool.shutdownNow(); assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); }
    }
    @Test void newRecordsAndEarlierSnapshotSurviveReopening() throws Exception {
        OrderDTO order = complete(uid);
        ReviewDTO review = f.reviews.save(uid, new ReviewRequest(order.getId(), product.getId(), 5, "评价"));
        FileStore restarted = new FileStore(f.store.getPath().toString());
        assertEquals(3, new FulfillmentService(restarted).detail(uid, order.getId()).getEvents().size());
        assertEquals(review.getId(), new ReviewService(restarted).mine(uid).get(0).getId());
        Path oldFile = temp.resolve("earlier.bin");
        Files.copy(Paths.get("test/fixtures/store-before-priority.bin"), oldFile);
        FileStore old = new FileStore(oldFile.toString());
        assertEquals(1, new CartService(old).list(1).size());
        FulfillmentService upgraded = new FulfillmentService(old);
        assertTrue(upgraded.detail(1, 1).getEvents().isEmpty());
        assertEquals("CREATED", upgraded.detail(1, 1).getOrder().getStatus());
        assertTrue(new ReviewService(old).mine(1).isEmpty());
        assertEquals("testhash", old.read(s -> s.getUsers().get(1L).getPasswordHash()));
    }
}
