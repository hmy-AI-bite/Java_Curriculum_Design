package com.ascent.server;

import com.ascent.BackendFixture;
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
