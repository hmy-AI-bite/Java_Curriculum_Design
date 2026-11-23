package com.ascent.server;

import com.ascent.BackendFixture;
import com.ascent.common.ErrorCode;
import com.ascent.common.OpCode;
import com.ascent.common.dto.*;
import com.ascent.common.protocol.Request;
import com.ascent.common.protocol.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RequestDispatcherTest {
    @TempDir Path temp;
    private BackendFixture f;
    private ClientSession session;

    @BeforeEach void setUp() throws Exception {
        f = new BackendFixture(temp);
        session = new ClientSession();
    }

    private Response call(int op, Object payload) {
        return f.dispatcher.dispatch(new Request(op, payload), session);
    }

    @Test void guestCanBrowseButCannotOrderOrManage() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        assertTrue(call(OpCode.LIST_PRODUCTS, null).isOk());
        assertTrue(call(OpCode.GET_PRODUCT, Math.toIntExact(p.getId())).isOk());
        assertTrue(call(OpCode.GET_PRODUCT, p.getId()).isOk());
        for (int op : new int[]{OpCode.CREATE_ORDER, OpCode.LIST_ORDERS,
                OpCode.ADMIN_SAVE_PRODUCT, OpCode.ADMIN_DELETE_PRODUCT}) {
            assertEquals(ErrorCode.FORBIDDEN, call(op, null).getCode());
        }
    }

    @Test void regularUserCannotMutateProducts() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        session.login(f.user);
        assertEquals(ErrorCode.FORBIDDEN, call(OpCode.ADMIN_SAVE_PRODUCT, p).getCode());
        assertEquals(ErrorCode.FORBIDDEN, call(OpCode.ADMIN_DELETE_PRODUCT, p.getId()).getCode());
        assertEquals(10, f.products.get(p.getId()).getStock());
    }

    @Test void adminCanCreateUpdateAndDelete() {
        session.login(f.admin);
        Response created = call(OpCode.ADMIN_SAVE_PRODUCT,
                new ProductDTO(0, "新药", null, null, null, 100, 5, "西药"));
        assertTrue(created.isOk());
        ProductDTO p = (ProductDTO) created.getData();
        assertTrue(call(OpCode.ADMIN_SAVE_PRODUCT,
                new ProductDTO(p.getId(), "更新", null, null, null, 200, 3, "西药")).isOk());
        assertEquals(Boolean.TRUE, call(OpCode.ADMIN_DELETE_PRODUCT, p.getId()).getData());
        assertEquals(ErrorCode.NOT_FOUND, call(OpCode.GET_PRODUCT, p.getId()).getCode());
    }

    @Test void ordersUseOnlyAuthenticatedUserAndRejectUserIdArgument() throws Exception {
        ProductDTO p = f.product("药", 100, 10);
        session.login(f.user);
        Response placed = call(OpCode.CREATE_ORDER, new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 1))));
        assertTrue(placed.isOk());
        assertEquals(f.user.getId(), ((OrderDTO) placed.getData()).getUserId());
        assertEquals(ErrorCode.VALIDATION, call(OpCode.LIST_ORDERS, f.other.getId()).getCode());
        session.login(f.other);
        assertTrue(((List<?>) call(OpCode.LIST_ORDERS, null).getData()).isEmpty());
    }

    @Test void registerDoesNotLogInAndFailedReloginClearsOldIdentity() {
        assertTrue(call(OpCode.REGISTER, new RegisterRequest("newuser", "secret123")).isOk());
        assertFalse(session.isLoggedIn());
        assertTrue(call(OpCode.LOGIN, new LoginRequest("admin", "secret123")).isOk());
        assertTrue(session.isAdmin());
        assertEquals(ErrorCode.AUTH_FAILED, call(OpCode.LOGIN, new LoginRequest("alice", "wrong")).getCode());
        assertFalse(session.isLoggedIn());
    }

    @Test void wrongTypesAndUnknownOperationsReturnErrors() {
        assertEquals(ErrorCode.VALIDATION, call(OpCode.LIST_PRODUCTS, "wrong").getCode());
        assertEquals(ErrorCode.VALIDATION, call(OpCode.GET_PRODUCT, 1.0).getCode());
        assertEquals(ErrorCode.VALIDATION, call(OpCode.LOGIN, null).getCode());
        assertEquals(ErrorCode.VALIDATION, f.dispatcher.dispatch(null, session).getCode());
        assertEquals(ErrorCode.NOT_IMPLEMENTED, call(999, null).getCode());
    }
}
