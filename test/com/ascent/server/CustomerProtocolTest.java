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

class CustomerProtocolTest {
    @TempDir Path temp;
    @Test void allNewOperationsRequireLoginAndHaveCorrectFrameLengths() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        int[] operations = {210, 211, 212, 213, 220, 221, 230, 231, 232, 233, 310, 311, 320};
        for (int op : operations) {
            assertTrue(Protocol.isKnown(op));
            int common = CustomerOperations.commonOp(op);
            assertTrue(CustomerOperations.supports(common));
            Object[] args = CustomerOperations.hasPayload(common) ? new Object[]{"bad-token", null} : new Object[]{"bad-token"};
            assertEquals(ErrorCode.UNAUTHENTICATED, f.v2.dispatch(op, args).getErrorCode());
            assertEquals(com.ascent.common.ErrorCode.FORBIDDEN,
                    f.dispatcher.dispatch(new Request(common, null), new ClientSession()).getCode());
        }
        assertFalse(Protocol.isKnown(299));
        assertEquals(-1, V2Dispatcher.payloadCount(299));
    }
    @Test void bothProtocolsEnforceAdminRoleAndRejectWrongPayloads() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        String token = ((LoginResult) f.v2.dispatch(Protocol.OP_LOGIN, "alice", "secret123").getData()).getToken();
        ClientSession session = new ClientSession(); session.login(f.user);
        for (int common : new int[]{OpCode.ADMIN_LIST_REFUNDS, OpCode.ADMIN_LIST_TICKETS}) {
            assertEquals(com.ascent.common.ErrorCode.FORBIDDEN,
                    f.dispatcher.dispatch(new Request(common, null), session).getCode());
        }
        assertEquals(com.ascent.common.ErrorCode.FORBIDDEN, f.dispatcher.dispatch(
                new Request(OpCode.ADMIN_REVIEW_REFUND, new RefundReviewRequest(1, true, "越权")), session).getCode());
        for (int v2 : new int[]{Protocol.OP_ADMIN_LIST_REFUNDS, Protocol.OP_ADMIN_LIST_TICKETS})
            assertEquals(ErrorCode.PERMISSION_DENIED, f.v2.dispatch(v2, token).getErrorCode());
        assertEquals(ErrorCode.PERMISSION_DENIED, f.v2.dispatch(Protocol.OP_ADMIN_REVIEW_REFUND, token,
                new RefundReviewRequest(1, true, "越权")).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_SET_CART_ITEM, token, "wrong").getErrorCode());
        assertEquals(ErrorCode.VALIDATION_ERROR, f.v2.dispatch(Protocol.OP_GET_CART, token, 1).getErrorCode());
        assertEquals(com.ascent.common.ErrorCode.VALIDATION,
                f.dispatcher.dispatch(new Request(OpCode.GET_CART, 1), session).getCode());
        assertEquals(ErrorCode.NOT_FOUND, f.v2.dispatch(Protocol.OP_REPLY_TICKET, token,
                new TicketReplyRequest(999, "不存在")).getErrorCode());
        assertTrue(f.v2.dispatch(Protocol.OP_GET_CART, token).isOk());
    }
    @Test void commonProtocolCompletesCartRefundAndCustomerSupport() throws Exception {
        BackendFixture f = new BackendFixture(temp);
        ProductDTO product = f.product("商品", 199, 5);
        ClientSession customer = new ClientSession(), admin = new ClientSession();
        customer.login(f.user); admin.login(f.admin);
        assertTrue(f.dispatcher.dispatch(new Request(OpCode.SET_CART_ITEM, new OrderItemDTO(product.getId(), 2)), customer).isOk());
        Response response = f.dispatcher.dispatch(new Request(OpCode.CHECKOUT_CART, null), customer);
        assertTrue(response.isOk());
        OrderDTO order = (OrderDTO) response.getData();
        RefundDTO refund = (RefundDTO) f.dispatcher.dispatch(new Request(OpCode.APPLY_REFUND,
                new RefundRequest(order.getId(), "售后原因")), customer).getData();
        assertEquals(398, refund.getAmountCents());
        RefundDTO reviewed = (RefundDTO) f.dispatcher.dispatch(new Request(OpCode.ADMIN_REVIEW_REFUND,
                new RefundReviewRequest(refund.getId(), true, "通过")), admin).getData();
        assertEquals("APPROVED", reviewed.getStatus());
        TicketDTO ticket = (TicketDTO) f.dispatcher.dispatch(new Request(OpCode.OPEN_TICKET,
                new OpenTicketRequest(order.getId(), "退款咨询", "是否处理？")), customer).getData();
        assertTrue(f.dispatcher.dispatch(new Request(OpCode.REPLY_TICKET,
                new TicketReplyRequest(ticket.getId(), "已经处理")), admin).isOk());
        TicketDTO closed = (TicketDTO) f.dispatcher.dispatch(new Request(OpCode.CLOSE_TICKET, ticket.getId()), customer).getData();
        assertEquals("CLOSED", closed.getStatus());
        assertEquals(2, closed.getMessages().size());
        assertEquals(5, f.products.get(product.getId()).getStock());
    }
}
