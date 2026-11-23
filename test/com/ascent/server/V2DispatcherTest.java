package com.ascent.server;

import com.ascent.BackendFixture;
import com.ascent.common.dto.ProductDTO;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;
import com.ascent.shared.dto.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class V2DispatcherTest {
    @TempDir Path temp;
    private BackendFixture f;

    @BeforeEach void setUp() throws Exception {
        f = new BackendFixture(temp);
    }

    private String login(String username) {
        Result<?> result = f.v2.dispatch(Protocol.OP_LOGIN, username, "secret123");
        assertTrue(result.isOk());
        return ((LoginResult) result.getData()).getToken();
    }

    @Test void registrationAndAuthenticationErrorsMatchFrontendCodes() {
        assertEquals(Boolean.TRUE, f.v2.dispatch(Protocol.OP_REGISTER, "newuser", "secret123").getData());
        assertEquals(ErrorCode.USER_EXISTS, f.v2.dispatch(Protocol.OP_REGISTER, "newuser", "secret123").getErrorCode());
        assertEquals(ErrorCode.AUTH_FAILED, f.v2.dispatch(Protocol.OP_LOGIN, "alice", "wrong").getErrorCode());
        assertEquals(ErrorCode.UNAUTHENTICATED, f.v2.dispatch(Protocol.OP_LIST_ORDERS, "fake-token").getErrorCode());
        assertEquals(ErrorCode.PERMISSION_DENIED,
                f.v2.dispatch(Protocol.OP_ADMIN_DELETE_PRODUCT, login("alice"), 1).getErrorCode());
    }

    @Test void catalogUsesFrontendDtoAndYuanAmounts() throws Exception {
        ProductDTO p = f.product("阿司匹林", 1234, 10);
        assertEquals(Collections.singletonList("西药"), f.v2.dispatch(Protocol.OP_GET_CATEGORIES).getData());
        List<?> rows = (List<?>) f.v2.dispatch(Protocol.OP_GET_PRODUCTS, "西药").getData();
        ProductDto dto = (ProductDto) rows.get(0);
        assertEquals(p.getId(), dto.getId());
        assertEquals(new BigDecimal("12.34"), dto.getPrice());
        assertEquals("ss.jpg", dto.getStructure());
        assertEquals(1, ((List<?>) f.v2.dispatch(Protocol.OP_SEARCH_PRODUCTS, "阿司").getData()).size());
        assertEquals(1, ((List<?>) f.v2.dispatch(Protocol.OP_GET_ALL_PRODUCTS).getData()).size());
    }

    @Test void fakeClientPriceAndNameAreIgnoredAndHistoryKeepsSnapshot() throws Exception {
        ProductDTO p = f.product("原名称", 1234, 10);
        String alice = login("alice");
        Result<?> placed = f.v2.dispatch(Protocol.OP_PLACE_ORDER, alice,
                Collections.singletonList(new CartItemDto((int) p.getId(), "伪造名称", BigDecimal.ZERO, 2)));
        assertTrue(placed.isOk());
        OrderDto order = (OrderDto) placed.getData();
        assertEquals(new BigDecimal("24.68"), order.getTotalAmount());
        assertEquals("原名称", order.getLines().get(0).getProductName());
        assertEquals(new BigDecimal("12.34"), order.getLines().get(0).getUnitPrice());
        assertEquals(8, f.products.get(p.getId()).getStock());
        assertTrue(order.getCreatedAt().contains("T"));
        f.products.save(new ProductDTO(p.getId(), "新名称", null, null, null, 1, 8, "西药"));
        OrderDto history = (OrderDto) ((List<?>) f.v2.dispatch(Protocol.OP_LIST_ORDERS, alice).getData()).get(0);
        assertEquals(order.getOrderNo(), history.getOrderNo());
        assertEquals("原名称", history.getLines().get(0).getProductName());
        assertEquals(new BigDecimal("12.34"), history.getLines().get(0).getUnitPrice());
        assertTrue(((List<?>) f.v2.dispatch(Protocol.OP_LIST_ORDERS, login("bobby")).getData()).isEmpty());
    }

    @Test void adminOperationsPreserveSpecAndValidateFractionalCents() {
        String admin = login("admin");
        ProductDto p = new ProductDto();
        p.setName("新药"); p.setPrice(new BigDecimal("12.34")); p.setStock(10); p.setSpec("280g");
        Result<?> result = f.v2.dispatch(Protocol.OP_ADMIN_CREATE_PRODUCT, admin, p);
        assertTrue(result.isOk());
        p = (ProductDto) result.getData();
        assertEquals("280g", p.getSpec());
        p.setPrice(new BigDecimal("19.99"));
        assertEquals(Boolean.TRUE, f.v2.dispatch(Protocol.OP_ADMIN_UPDATE_PRODUCT, admin, p).getData());
        ProductDto saved = (ProductDto) ((List<?>) f.v2.dispatch(Protocol.OP_GET_ALL_PRODUCTS).getData()).get(0);
        assertEquals(new BigDecimal("19.99"), saved.getPrice());
        assertEquals("280g", saved.getSpec());
        p.setPrice(new BigDecimal("0.001"));
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_ADMIN_UPDATE_PRODUCT, admin, p).getErrorCode());
        assertEquals(Boolean.TRUE, f.v2.dispatch(Protocol.OP_ADMIN_DELETE_PRODUCT, admin, p.getId()).getData());
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, f.v2.dispatch(Protocol.OP_ADMIN_DELETE_PRODUCT, admin, p.getId()).getErrorCode());
    }

    @Test void malformedAndEmptyCartsReturnUsefulErrors() {
        String token = login("alice");
        assertEquals(ErrorCode.EMPTY_CART, f.v2.dispatch(Protocol.OP_PLACE_ORDER, token, Collections.emptyList()).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR,
                f.v2.dispatch(Protocol.OP_PLACE_ORDER, token, Collections.singletonList("wrong")).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_LIST_ORDERS, token, 999).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_GET_PRODUCTS, 1).getErrorCode());
        assertEquals(ErrorCode.UNKNOWN_OP, f.v2.dispatch(199).getErrorCode());
    }
}
