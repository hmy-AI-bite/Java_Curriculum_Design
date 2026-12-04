package com.ascent.server;

import com.ascent.BackendFixture;
import com.ascent.common.OpCode;
import com.ascent.common.dto.*;
import com.ascent.common.protocol.*;
import com.ascent.shared.*;
import com.ascent.shared.dto.LoginResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AdminMetricsProtocolTest {
    @TempDir Path temp;
    private String token(BackendFixture f, String name) {
        return ((LoginResult) f.v2.dispatch(Protocol.OP_LOGIN, name, "secret123").getData()).getToken();
    }
    @Test void allMetricsOperationsRequireAnAdministratorInBothProtocols() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO p = f.product("商品", 100, 5);
        String user = token(f, "alice"); ClientSession ordinary = new ClientSession(); ordinary.login(f.user);
        Map<Integer, Object> payloads = new LinkedHashMap<>();
        payloads.put(340, new StockThresholdRequest(p.getId(), 2)); payloads.put(341, null);
        payloads.put(342, p.getId()); payloads.put(350, null);
        for (Map.Entry<Integer, Object> e : payloads.entrySet()) {
            int common = CustomerOperations.commonOp(e.getKey());
            assertTrue(Protocol.isKnown(e.getKey()));
            Object[] args = CustomerOperations.hasPayload(common) ? new Object[]{user, e.getValue()} : new Object[]{user};
            assertEquals(ErrorCode.PERMISSION_DENIED, f.v2.dispatch(e.getKey(), args).getErrorCode());
            args[0] = "bad-token";
            assertEquals(ErrorCode.UNAUTHENTICATED, f.v2.dispatch(e.getKey(), args).getErrorCode());
            assertEquals(com.ascent.common.ErrorCode.FORBIDDEN,
                    f.dispatcher.dispatch(new Request(common, e.getValue()), ordinary).getCode());
        }
    }
    @Test void bothProtocolsReturnMetricsAndValidatePayloadTypesAndFrameLengths() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO p = f.product("商品", 100, 5);
        String admin = token(f, "admin"); ClientSession session = new ClientSession(); session.login(f.admin);
        StockAlertDTO status = (StockAlertDTO) f.dispatcher.dispatch(new Request(OpCode.ADMIN_SET_STOCK_THRESHOLD,
                new StockThresholdRequest(p.getId(), 5)), session).getData();
        assertEquals("LOW_STOCK", status.getLevel());
        assertEquals(1, ((List<?>) f.v2.dispatch(Protocol.OP_ADMIN_LIST_STOCK_ALERTS, admin).getData()).size());
        assertEquals(5, ((StockAlertDTO) f.v2.dispatch(Protocol.OP_ADMIN_GET_STOCK_STATUS, admin, p.getId()).getData()).getThreshold());
        StatisticsDTO stats = (StatisticsDTO) f.v2.dispatch(Protocol.OP_ADMIN_GET_STATISTICS, admin, null).getData();
        assertEquals(0, stats.getOrderCount());
        assertEquals(1, stats.getLowStockCount());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_ADMIN_GET_STATISTICS, admin).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_ADMIN_GET_STATISTICS, admin, "wrong").getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_ADMIN_SET_STOCK_THRESHOLD, admin, "wrong").getErrorCode());
        assertEquals(ErrorCode.NOT_FOUND, f.v2.dispatch(Protocol.OP_ADMIN_GET_STOCK_STATUS, admin, 999L).getErrorCode());
        assertTrue(f.dispatcher.dispatch(new Request(OpCode.ADMIN_GET_STATISTICS, null), session).isOk());
    }
}
