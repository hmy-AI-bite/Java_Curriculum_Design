package com.ascent.server;

import com.ascent.BackendFixture;
import com.ascent.client.*;
import com.ascent.common.OpCode;
import com.ascent.common.dto.*;
import com.ascent.common.protocol.Request;
import com.ascent.common.protocol.Response;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;
import com.ascent.shared.dto.CartItemDto;
import com.ascent.shared.dto.LoginResult;
import com.ascent.shared.dto.OrderDto;
import com.ascent.shared.dto.ProductDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class SocketIntegrationTest {
    @TempDir Path temp;
    private BackendFixture f;

    @BeforeEach void setUp() throws Exception {
        f = new BackendFixture(temp);
    }

    @Test void commonProtocolCompletesPurchaseAndKeepsSessionOnOneConnection() throws Exception {
        ProductDTO p = f.product("药", 199, 5);
        try (LoopbackServer server = new LoopbackServer(); Wire a = new Wire(server.port(), true);
             Wire b = new Wire(server.port(), false)) {
            assertTrue(a.common(OpCode.LOGIN, new LoginRequest("alice", "secret123")).isOk());
            Response placed = a.common(OpCode.CREATE_ORDER,
                    new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 2))));
            assertEquals(398, ((OrderDTO) placed.getData()).getTotalCents());
            assertEquals(3, ((ProductDTO) a.common(OpCode.GET_PRODUCT, p.getId()).getData()).getStock());
            assertEquals(1, ((List<?>) a.common(OpCode.LIST_ORDERS, null).getData()).size());
            assertEquals(com.ascent.common.ErrorCode.FORBIDDEN, b.common(OpCode.LIST_ORDERS, null).getCode());
        }
    }

    @Test void v2TokenWorksAcrossConnectionsAndForgedPriceIsIgnored() throws Exception {
        ProductDTO p = f.product("原名称", 1234, 5);
        String token;
        try (LoopbackServer server = new LoopbackServer()) {
            try (Wire auth = new Wire(server.port(), false)) {
                token = ((LoginResult) auth.v2(Protocol.OP_LOGIN, "alice", "secret123").getData()).getToken();
            }
            // 登录连接关闭后，订单控制器的新连接仍可以使用同一 token。
            try (Wire order = new Wire(server.port(), false)) {
                Result<?> placed = order.v2(Protocol.OP_PLACE_ORDER, token,
                        Collections.singletonList(new CartItemDto((int) p.getId(), "伪造", BigDecimal.ZERO, 2)));
                assertTrue(placed.isOk());
                assertEquals(new BigDecimal("24.68"), ((OrderDto) placed.getData()).getTotalAmount());
                ProductDto current = (ProductDto) ((List<?>) order.v2(Protocol.OP_GET_ALL_PRODUCTS).getData()).get(0);
                assertEquals(3, current.getStock());
                assertEquals(ErrorCode.STOCK_NOT_ENOUGH, order.v2(Protocol.OP_PLACE_ORDER, token,
                        Collections.singletonList(new CartItemDto((int) p.getId(), "药", BigDecimal.ZERO, 4))).getErrorCode());
                assertEquals(1, ((List<?>) order.v2(Protocol.OP_LIST_ORDERS, token).getData()).size());
                current = (ProductDto) ((List<?>) order.v2(Protocol.OP_GET_ALL_PRODUCTS).getData()).get(0);
                assertEquals(3, current.getStock());
            }
        }
    }

    @Test void rejectedV2RequestDoesNotDesynchronizeFollowingRequest() throws Exception {
        try (LoopbackServer server = new LoopbackServer(); Wire wire = new Wire(server.port(), false)) {
            assertEquals(ErrorCode.UNAUTHENTICATED,
                    wire.v2(Protocol.OP_ADMIN_DELETE_PRODUCT, "fake", 1).getErrorCode());
            assertTrue(wire.v2(Protocol.OP_GET_CATEGORIES).isOk());
            assertEquals(ErrorCode.VALIDATION_ERROR, wire.v2(Protocol.OP_GET_PRODUCTS, 123).getErrorCode());
            assertTrue(wire.v2(Protocol.OP_GET_ALL_PRODUCTS).isOk());
            assertEquals(ErrorCode.UNKNOWN_OP, wire.v2(999).getErrorCode());
            assertThrows(EOFException.class, () -> wire.in.readObject());
        }
    }

    @Test void moreThanEightPersistentConnectionsCanFinishHandshake() throws Exception {
        // 使用生产 SocketServer，覆盖旧测试自建 cached 线程池而漏掉的固定八线程问题。
        try (LoopbackServer server = new LoopbackServer()) {
            List<Wire> clients = new ArrayList<>();
            try {
                for (int i = 0; i < 12; i++) clients.add(new Wire(server.port(), false));
                for (Wire client : clients) assertTrue(client.v2(Protocol.OP_GET_CATEGORIES).isOk());
            } finally {
                for (Wire client : clients) client.close();
            }
        }
    }

    @Test void httpMisconnectionDoesNotBreakTheServer() throws Exception {
        try (LoopbackServer server = new LoopbackServer()) {
            try (Socket browser = new Socket("127.0.0.1", server.port())) {
                browser.setSoTimeout(3000);
                browser.getOutputStream().write("GET / HTTP/1.1\r\nHost: localhost\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                browser.getOutputStream().flush();
                assertEquals(4, browser.getInputStream().readNBytes(4).length); // 服务端对象流头
                assertEquals(-1, browser.getInputStream().read()); // 只关闭错误连接
            }
            try (Wire client = new Wire(server.port(), false)) {
                assertTrue(client.v2(Protocol.OP_GET_ALL_PRODUCTS).isOk());
            }
        }
    }

    @Test void stoppingServerClosesActiveClientConnections() throws Exception {
        try (LoopbackServer server = new LoopbackServer(); Wire client = new Wire(server.port(), false)) {
            assertTrue(client.v2(Protocol.OP_GET_CATEGORIES).isOk());
            server.close();
            assertThrows(IOException.class, () -> client.v2(Protocol.OP_GET_CATEGORIES));
        }
    }

    @Test void incompleteHandshakeTimesOutAndReleasesSocket() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             Socket stalled = new Socket("127.0.0.1", listener.getLocalPort())) {
            Future<?> task = worker.submit(new ClientHandler(listener.accept(), f.dispatcher, f.v2, 250, 500));
            stalled.setSoTimeout(3000);
            assertEquals(4, stalled.getInputStream().readNBytes(4).length);
            // 客户端始终不发对象流头，服务端必须自行超时关闭，不能永久占用线程。
            assertEquals(-1, stalled.getInputStream().read());
            task.get(3, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test void v21SocketCompletesSavedCartRefundAndSupportAcrossConnections() throws Exception {
        ProductDTO p = f.product("商品", 199, 5);
        try (LoopbackServer server = new LoopbackServer(); Wire buyer = new Wire(server.port(), false);
             Wire admin = new Wire(server.port(), false)) {
            String token = ((LoginResult) buyer.v2(Protocol.OP_LOGIN, "alice", "secret123").getData()).getToken();
            String adminToken = ((LoginResult) admin.v2(Protocol.OP_LOGIN, "admin", "secret123").getData()).getToken();
            assertTrue(buyer.v2(Protocol.OP_SET_CART_ITEM, token, new OrderItemDTO(p.getId(), 2)).isOk());
            try (Wire reopened = new Wire(server.port(), false)) {
                List<?> cart = (List<?>) reopened.v2(Protocol.OP_GET_CART, token).getData();
                assertEquals(2, ((CartLineDTO) cart.get(0)).getQuantity());
            }
            OrderDto order = (OrderDto) buyer.v2(Protocol.OP_CHECKOUT_CART, token).getData();
            assertEquals(new BigDecimal("3.98"), order.getTotalAmount());
            assertEquals("CREATED", order.getStatus());
            assertTrue(((List<?>) buyer.v2(Protocol.OP_GET_CART, token).getData()).isEmpty());
            RefundDTO refund = (RefundDTO) buyer.v2(Protocol.OP_APPLY_REFUND, token,
                    new RefundRequest(order.getId(), "售后退款")).getData();
            assertEquals(1, ((List<?>) admin.v2(Protocol.OP_ADMIN_LIST_REFUNDS, adminToken).getData()).size());
            assertTrue(admin.v2(Protocol.OP_ADMIN_REVIEW_REFUND, adminToken,
                    new RefundReviewRequest(refund.getId(), true, "通过")).isOk());
            OrderDto history = (OrderDto) ((List<?>) buyer.v2(Protocol.OP_LIST_ORDERS, token).getData()).get(0);
            assertEquals("REFUNDED", history.getStatus());
            TicketDTO ticket = (TicketDTO) buyer.v2(Protocol.OP_OPEN_TICKET, token,
                    new OpenTicketRequest(order.getId(), "售后咨询", "退款进度？")).getData();
            assertTrue(admin.v2(Protocol.OP_REPLY_TICKET, adminToken,
                    new TicketReplyRequest(ticket.getId(), "已经处理")).isOk());
            assertEquals(1, ((List<?>) admin.v2(Protocol.OP_ADMIN_LIST_TICKETS, adminToken).getData()).size());
            TicketDTO closed = (TicketDTO) buyer.v2(Protocol.OP_CLOSE_TICKET, token, ticket.getId()).getData();
            assertEquals("CLOSED", closed.getStatus());
            assertEquals(2, closed.getMessages().size());
            assertEquals(ErrorCode.VALIDATION_ERROR, buyer.v2(Protocol.OP_SET_CART_ITEM, token, "wrong").getErrorCode());
            assertTrue(buyer.v2(Protocol.OP_GET_CART, token).isOk());
            assertEquals(5, f.products.get(p.getId()).getStock());
        }
    }

    @Test void shippingAndReviewsWorkAcrossCommonAndV2Sockets() throws Exception {
        ProductDTO p = f.product("商品", 199, 5);
        try (LoopbackServer server = new LoopbackServer(); Wire buyer = new Wire(server.port(), false);
             Wire admin = new Wire(server.port(), false); Wire viewer = new Wire(server.port(), false)) {
            assertTrue(buyer.common(OpCode.LOGIN, new LoginRequest("alice", "secret123")).isOk());
            String adminToken = ((LoginResult) admin.v2(Protocol.OP_LOGIN, "admin", "secret123").getData()).getToken();
            OrderDTO order = (OrderDTO) buyer.common(OpCode.CREATE_ORDER,
                    new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 1)))).getData();
            assertEquals(1, ((List<?>) admin.v2(Protocol.OP_ADMIN_LIST_ORDERS, adminToken).getData()).size());
            assertTrue(admin.v2(Protocol.OP_ADMIN_SHIP_ORDER, adminToken,
                    new ShipOrderRequest(order.getId(), "演示物流", "NO-1")).isOk());
            OrderDetailDTO completed = (OrderDetailDTO) buyer.common(OpCode.CONFIRM_RECEIPT, order.getId()).getData();
            assertEquals("COMPLETED", completed.getOrder().getStatus());
            ReviewDTO review = (ReviewDTO) buyer.common(OpCode.SAVE_REVIEW,
                    new ReviewRequest(order.getId(), p.getId(), 5, "满意")).getData();
            assertTrue(admin.v2(Protocol.OP_ADMIN_REPLY_REVIEW, adminToken,
                    new ReviewReplyRequest(review.getId(), "感谢反馈")).isOk());
            assertEquals(ErrorCode.VALIDATION_ERROR, viewer.v2(Protocol.OP_GET_PRODUCT_REVIEWS, "wrong").getErrorCode());
            ReviewPageDTO publicPage = (ReviewPageDTO) viewer.v2(Protocol.OP_GET_PRODUCT_REVIEWS,
                    new ReviewQuery(p.getId(), 0, 1, 10)).getData();
            assertEquals(new BigDecimal("5.00"), publicPage.getAverageRating());
            assertEquals("感谢反馈", publicPage.getRows().get(0).getAdminReply());
            assertEquals(3, completed.getEvents().size());
        }
    }

    @Test void stockAlertsAndStatisticsRefreshAfterPurchaseAndRefundOverSockets() throws Exception {
        ProductDTO p = f.product("商品", 199, 3);
        try (LoopbackServer server = new LoopbackServer(); Wire admin = new Wire(server.port(), false);
             Wire buyer = new Wire(server.port(), false)) {
            String adminToken = ((LoginResult) admin.v2(Protocol.OP_LOGIN, "admin", "secret123").getData()).getToken();
            assertTrue(admin.common(OpCode.LOGIN, new LoginRequest("admin", "secret123")).isOk());
            assertTrue(buyer.common(OpCode.LOGIN, new LoginRequest("alice", "secret123")).isOk());
            assertTrue(admin.v2(Protocol.OP_ADMIN_SET_STOCK_THRESHOLD, adminToken, new StockThresholdRequest(p.getId(), 1)).isOk());
            assertTrue(((List<?>) admin.v2(Protocol.OP_ADMIN_LIST_STOCK_ALERTS, adminToken).getData()).isEmpty());
            OrderDTO order = (OrderDTO) buyer.common(OpCode.CREATE_ORDER,
                    new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 2)))).getData();
            assertEquals(1, ((List<?>) admin.v2(Protocol.OP_ADMIN_LIST_STOCK_ALERTS, adminToken).getData()).size());
            StatisticsDTO beforeRefund = (StatisticsDTO) admin.common(OpCode.ADMIN_GET_STATISTICS, null).getData();
            assertEquals(1, beforeRefund.getOrderCount());
            assertEquals(398, beforeRefund.getNetOrderAmountCents());
            RefundDTO refund = (RefundDTO) buyer.common(OpCode.APPLY_REFUND, new RefundRequest(order.getId(), "申请退款")).getData();
            assertTrue(admin.v2(Protocol.OP_ADMIN_REVIEW_REFUND, adminToken,
                    new RefundReviewRequest(refund.getId(), true, "通过")).isOk());
            StatisticsDTO afterRefund = (StatisticsDTO) admin.v2(Protocol.OP_ADMIN_GET_STATISTICS, adminToken, null).getData();
            assertEquals(398, afterRefund.getRefundAmountCents());
            assertEquals(0, afterRefund.getNetQuantity());
            assertEquals(0, afterRefund.getNetOrderAmountCents());
            assertEquals(com.ascent.common.ErrorCode.FORBIDDEN, buyer.common(OpCode.ADMIN_GET_STATISTICS, null).getCode());
            assertEquals(ErrorCode.VALIDATION_ERROR, admin.v2(Protocol.OP_ADMIN_GET_STATISTICS, adminToken, "wrong").getErrorCode());
            StockAlertDTO status = (StockAlertDTO) admin.v2(Protocol.OP_ADMIN_GET_STOCK_STATUS, adminToken, p.getId()).getData();
            assertEquals("NORMAL", status.getLevel());
            assertEquals(3, status.getProduct().getStock());
        }
    }

    @Test void frontend24FramesHandleErrorsWithoutBreakingNextRequest() throws Exception {
        ProductDTO p = f.product("商品", 199, 10);
        try (LoopbackServer server = new LoopbackServer(); Wire wire = new Wire(server.port(), false)) {
            Result<?> found = wire.v2(Protocol.OP_SEARCH_PRODUCTS_V2,
                    new com.ascent.shared.dto.ProductQuery("cas", "50-78"));
            assertEquals(p.getId(), ((ProductDto) ((List<?>) found.getData()).get(0)).getId());
            assertEquals(ErrorCode.VALIDATION_ERROR, wire.v2(Protocol.OP_SEARCH_PRODUCTS_V2, "wrong").getErrorCode());
            assertTrue(wire.v2(Protocol.OP_GET_CATEGORIES).isOk());
            assertEquals(ErrorCode.UNAUTHENTICATED,
                    wire.v2(Protocol.OP_ADD_CART_ITEM, "fake", new CartDelta(p.getId(), 1)).getErrorCode());
            String token = ((LoginResult) wire.v2(Protocol.OP_LOGIN, "alice", "secret123").getData()).getToken();
            assertEquals(ErrorCode.VALIDATION_ERROR, wire.v2(Protocol.OP_ADD_CART_ITEM, token, null).getErrorCode());
            Result<?> added = wire.v2(Protocol.OP_ADD_CART_ITEM, token, new CartDelta(p.getId(), 3));
            assertEquals(3, ((CartLineDTO) ((List<?>) added.getData()).get(0)).getQuantity());
            assertEquals(ErrorCode.STOCK_NOT_ENOUGH,
                    wire.v2(Protocol.OP_ADD_CART_ITEM, token, new CartDelta(p.getId(), 8)).getErrorCode());
            assertTrue(wire.v2(Protocol.OP_SET_CART_ITEM, token, new OrderItemDTO(p.getId(), 2)).isOk());
            assertEquals(2, ((CartLineDTO) ((List<?>) wire.v2(Protocol.OP_GET_CART, token).getData()).get(0)).getQuantity());
        }
    }

    @Test void sameAccountCanAddFromTwoSocketConnectionsWithoutLosingQuantity() throws Exception {
        ProductDTO p = f.product("商品", 199, 10);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try (LoopbackServer server = new LoopbackServer(); Wire a = new Wire(server.port(), false);
             Wire b = new Wire(server.port(), false)) {
            String token = ((LoginResult) a.v2(Protocol.OP_LOGIN, "alice", "secret123").getData()).getToken();
            CountDownLatch start = new CountDownLatch(1);
            Future<Result<?>> first = workers.submit(() -> { start.await(); return a.v2(Protocol.OP_ADD_CART_ITEM, token, new CartDelta(p.getId(), 3)); });
            Future<Result<?>> second = workers.submit(() -> { start.await(); return b.v2(Protocol.OP_ADD_CART_ITEM, token, new CartDelta(p.getId(), 4)); });
            start.countDown();
            assertTrue(first.get(5, TimeUnit.SECONDS).isOk());
            assertTrue(second.get(5, TimeUnit.SECONDS).isOk());
            assertEquals(7, ((CartLineDTO) ((List<?>) a.v2(Protocol.OP_GET_CART, token).getData()).get(0)).getQuantity());
            assertEquals(10, f.products.get(p.getId()).getStock());
        } finally { workers.shutdownNow(); assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS)); }
    }

    /** 使用同步下来的真实前端控制器，验证其类型转换与正式后端契约；不启动 MockServer。 */
    @Test void latestFrontendControllersCompleteCommerceWorkflowAgainstRealBackend() throws Exception {
        ProductDTO p = f.product("商品", 199, 8);
        try (LoopbackServer server = new LoopbackServer()) {
            String host = "127.0.0.1";
            SocketAuthController auth = new SocketAuthController(host, server.port());
            SocketProductController products = new SocketProductController(host, server.port());
            SocketCartController cart = new SocketCartController(host, server.port());
            SocketOrderController orders = new SocketOrderController(host, server.port());
            SocketReviewController reviews = new SocketReviewController(host, server.port());
            SocketSupportController support = new SocketSupportController(host, server.port());
            try {
                String user = auth.login("alice", "secret123").getToken();
                String admin = auth.login("admin", "secret123").getToken();
                assertEquals(1, products.searchProducts("商品").size());
                assertEquals(2, cart.addQuantity(user, p.getId(), 2).get(0).getQuantity());
                OrderDto order = cart.checkout(user);
                assertEquals(new BigDecimal("3.98"), order.getTotalAmount());
                assertEquals(1, support.allOrders(admin).size());
                support.shipOrder(admin, new ShipOrderRequest(order.getId(), "课程物流", "TRACK24"));
                assertEquals("SHIPPED", orders.getOrderDetail(user, order.getId()).getOrder().getStatus());
                assertEquals("COMPLETED", orders.confirmReceipt(user, order.getId()).getOrder().getStatus());
                ReviewDTO review = reviews.save(user, new ReviewRequest(order.getId(), p.getId(), 5, "测试评价"));
                reviews.reply(admin, new ReviewReplyRequest(review.getId(), "感谢评价"));
                ReviewPageDTO page = reviews.list(new ReviewQuery(p.getId(), 5, 1, 1));
                assertEquals(1, page.getMatchedCount());
                assertEquals(new BigDecimal("5.00"), page.getAverageRating());
                assertEquals(1, reviews.mine(user).size());
                TicketDTO ticket = support.openTicket(user, new OpenTicketRequest(order.getId(), "咨询", "测试咨询"));
                assertEquals(1, support.allTickets(admin).size());
                support.replyTicket(admin, new TicketReplyRequest(ticket.getId(), "已处理"));
                assertEquals(2, support.closeTicket(user, ticket.getId()).getMessages().size());
                RefundDTO refund = support.applyRefund(user, new RefundRequest(order.getId(), "测试退款"));
                assertEquals(1, support.allRefunds(admin).size());
                support.reviewRefund(admin, new RefundReviewRequest(refund.getId(), true, "通过"));
                assertEquals("REFUNDED", orders.listMyOrders(user).get(0).getStatus());
                assertEquals(398, support.statistics(admin, null).getRefundAmountCents());
                assertEquals(0, support.statistics(admin, null).getNetQuantity());
                support.setThreshold(admin, new StockThresholdRequest(p.getId(), 8));
                assertEquals(1, support.stockAlerts(admin).size());
                assertEquals(8, support.stockStatus(admin, p.getId()).getProduct().getStock());
            } finally {
                auth.close(); products.close(); cart.close(); orders.close(); reviews.close(); support.close();
            }
        }
    }

    private final class LoopbackServer implements AutoCloseable {
        private final SocketServer server = new SocketServer(0, f.dispatcher, f.v2);
        private final ExecutorService pool = Executors.newSingleThreadExecutor();
        private final Future<?> accept;

        LoopbackServer() throws IOException {
            accept = pool.submit(() -> {
                try {
                    server.serve();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }

        int port() { return server.getPort(); }

        @Override public void close() throws Exception {
            try {
                server.close();
                accept.get(5, TimeUnit.SECONDS);
            } finally {
                pool.shutdownNow();
                assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
            }
        }
    }

    private static final class Wire implements AutoCloseable {
        private final Socket socket;
        private final ObjectInputStream in;
        private final ObjectOutputStream out;

        Wire(int port, boolean inputFirst) throws IOException {
            socket = new Socket("127.0.0.1", port);
            socket.setSoTimeout(5000);
            // inputFirst 证明服务端在等待客户端头之前确实发送并 flush 了自己的头。
            if (inputFirst) {
                in = new ObjectInputStream(socket.getInputStream());
                out = new ObjectOutputStream(socket.getOutputStream());
                out.flush();
            } else {
                out = new ObjectOutputStream(socket.getOutputStream());
                out.flush();
                in = new ObjectInputStream(socket.getInputStream());
            }
        }

        Response common(int op, Object payload) throws Exception {
            out.reset();
            out.writeObject(new Request(op, payload));
            out.flush();
            return (Response) in.readObject();
        }

        Result<?> v2(int op, Object... payload) throws Exception {
            out.reset();
            out.writeInt(op);
            for (Object item : payload) out.writeObject(item);
            out.flush();
            return (Result<?>) in.readObject();
        }

        @Override public void close() throws IOException { socket.close(); }
    }
}
