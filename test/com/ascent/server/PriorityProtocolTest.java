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

class PriorityProtocolTest {
    @TempDir Path temp;
    @Test void publicAndAuthenticatedOperationsHaveDistinctFramesAndPermissions() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO p = f.product("商品", 100, 5);
        ReviewQuery query = new ReviewQuery(p.getId(), 0, 1, 10);
        assertEquals(1, V2Dispatcher.payloadCount(Protocol.OP_GET_PRODUCT_REVIEWS));
        assertTrue(f.v2.dispatch(Protocol.OP_GET_PRODUCT_REVIEWS, query).isOk());
        assertTrue(f.dispatcher.dispatch(new Request(OpCode.GET_PRODUCT_REVIEWS, query), new ClientSession()).isOk());
        for (int op : new int[]{202, 203, 303, 304, 240, 241, 330}) {
            int common = CustomerOperations.commonOp(op);
            assertTrue(Protocol.isKnown(op));
            Object[] args = CustomerOperations.hasPayload(common) ? new Object[]{"bad", null} : new Object[]{"bad"};
            assertEquals(ErrorCode.UNAUTHENTICATED, f.v2.dispatch(op, args).getErrorCode());
            assertEquals(com.ascent.common.ErrorCode.FORBIDDEN,
                    f.dispatcher.dispatch(new Request(common, null), new ClientSession()).getCode());
        }
        String token = ((LoginResult) f.v2.dispatch(Protocol.OP_LOGIN, "alice", "secret123").getData()).getToken();
        assertEquals(ErrorCode.PERMISSION_DENIED, f.v2.dispatch(Protocol.OP_ADMIN_LIST_ORDERS, token).getErrorCode());
        assertEquals(ErrorCode.PERMISSION_DENIED, f.v2.dispatch(Protocol.OP_ADMIN_SHIP_ORDER, token,
                new ShipOrderRequest(1, "物流", "NO")).getErrorCode());
        assertEquals(ErrorCode.PERMISSION_DENIED, f.v2.dispatch(Protocol.OP_ADMIN_REPLY_REVIEW, token,
                new ReviewReplyRequest(1, "越权")).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_GET_PRODUCT_REVIEWS, "wrong").getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_GET_ORDER_DETAIL, token, 1.5).getErrorCode());
    }
    @Test void commonDispatchUsesServerIdentityAndExposesPublicSummary() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO p = f.product("商品", 100, 5);
        OrderDTO order = f.orders.create(f.user.getId(), new CreateOrderRequest(Collections.singletonList(new OrderItemDTO(p.getId(), 1))));
        ClientSession buyer = new ClientSession(), admin = new ClientSession(); buyer.login(f.user); admin.login(f.admin);
        assertTrue(f.dispatcher.dispatch(new Request(OpCode.ADMIN_SHIP_ORDER,
                new ShipOrderRequest(order.getId(), "物流", "NO")), admin).isOk());
        OrderDetailDTO completed = (OrderDetailDTO) f.dispatcher.dispatch(new Request(OpCode.CONFIRM_RECEIPT, order.getId()), buyer).getData();
        assertEquals("COMPLETED", completed.getOrder().getStatus());
        ReviewDTO review = (ReviewDTO) f.dispatcher.dispatch(new Request(OpCode.SAVE_REVIEW,
                new ReviewRequest(order.getId(), p.getId(), 4, "满意")), buyer).getData();
        assertTrue(f.dispatcher.dispatch(new Request(OpCode.ADMIN_REPLY_REVIEW,
                new ReviewReplyRequest(review.getId(), "谢谢")), admin).isOk());
        ReviewPageDTO page = (ReviewPageDTO) f.dispatcher.dispatch(new Request(OpCode.GET_PRODUCT_REVIEWS,
                new ReviewQuery(p.getId(), 0, 1, 10)), new ClientSession()).getData();
        assertEquals(1, page.getReviewCount());
        assertEquals("谢谢", page.getRows().get(0).getAdminReply());
        assertEquals(1, ((List<?>) f.dispatcher.dispatch(new Request(OpCode.LIST_MY_REVIEWS, null), buyer).getData()).size());
    }
}
