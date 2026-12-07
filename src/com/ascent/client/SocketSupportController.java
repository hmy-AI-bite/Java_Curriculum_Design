package com.ascent.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.ascent.common.dto.OpenTicketRequest;
import com.ascent.common.dto.OrderDetailDTO;
import com.ascent.common.dto.RefundDTO;
import com.ascent.common.dto.RefundRequest;
import com.ascent.common.dto.RefundReviewRequest;
import com.ascent.common.dto.ShipOrderRequest;
import com.ascent.common.dto.StatisticsDTO;
import com.ascent.common.dto.StatisticsQuery;
import com.ascent.common.dto.StockAlertDTO;
import com.ascent.common.dto.StockThresholdRequest;
import com.ascent.common.dto.TicketDTO;
import com.ascent.common.dto.TicketReplyRequest;
import com.ascent.shared.ApiException;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;
import com.ascent.common.dto.OrderDTO;
import com.ascent.shared.dto.ProductDto;

/** SupportController 的 socket 实现。 */
public final class SocketSupportController implements SupportController {

	private final SocketConnection connection;

	/** 连接默认服务器。 */
	public SocketSupportController() {
		this(Protocol.DEFAULT_HOST, Protocol.DEFAULT_PORT);
	}

	/**
	 * 连接指定服务器。
	 *
	 * @param host 地址
	 * @param port 端口
	 */
	public SocketSupportController(String host, int port) {
		connection = new SocketConnection(host, port);
	}

	public RefundDTO applyRefund(String token, RefundRequest request) throws IOException, ApiException {
		return one(call(Protocol.OP_APPLY_REFUND, token, request), RefundDTO.class);
	}

	public List<RefundDTO> myRefunds(String token) throws IOException, ApiException {
		return many(call(Protocol.OP_LIST_REFUNDS, token), RefundDTO.class);
	}

	public List<RefundDTO> allRefunds(String token) throws IOException, ApiException {
		return many(call(Protocol.OP_ADMIN_LIST_REFUNDS, token), RefundDTO.class);
	}

	public RefundDTO reviewRefund(String token, RefundReviewRequest request) throws IOException, ApiException {
		return one(call(Protocol.OP_ADMIN_REVIEW_REFUND, token, request), RefundDTO.class);
	}

	public TicketDTO openTicket(String token, OpenTicketRequest request) throws IOException, ApiException {
		return one(call(Protocol.OP_OPEN_TICKET, token, request), TicketDTO.class);
	}

	public List<TicketDTO> myTickets(String token) throws IOException, ApiException {
		return many(call(Protocol.OP_LIST_TICKETS, token), TicketDTO.class);
	}

	public TicketDTO replyTicket(String token, TicketReplyRequest request) throws IOException, ApiException {
		return one(call(Protocol.OP_REPLY_TICKET, token, request), TicketDTO.class);
	}

	public TicketDTO closeTicket(String token, long ticketId) throws IOException, ApiException {
		return one(call(Protocol.OP_CLOSE_TICKET, token, Long.valueOf(ticketId)), TicketDTO.class);
	}

	public List<TicketDTO> allTickets(String token) throws IOException, ApiException {
		return many(call(Protocol.OP_ADMIN_LIST_TICKETS, token), TicketDTO.class);
	}

	public List<OrderDTO> allOrders(String token) throws IOException, ApiException {
		return many(call(Protocol.OP_ADMIN_LIST_ORDERS, token), OrderDTO.class);
	}

	public OrderDetailDTO shipOrder(String token, ShipOrderRequest request) throws IOException, ApiException {
		return one(call(Protocol.OP_ADMIN_SHIP_ORDER, token, request), OrderDetailDTO.class);
	}

	public ProductDto saveProduct(String token, ProductDto product) throws IOException, ApiException {
		int op = product.getId() == 0 ? Protocol.OP_ADMIN_CREATE_PRODUCT : Protocol.OP_ADMIN_UPDATE_PRODUCT;
		com.ascent.shared.Result<?> result = call(op, token, product);
		if (op == Protocol.OP_ADMIN_UPDATE_PRODUCT) {
			return product;
		}
		return one(result, ProductDto.class);
	}

	public boolean deleteProduct(String token, int productId) throws IOException, ApiException {
		Object data = call(Protocol.OP_ADMIN_DELETE_PRODUCT, token, Integer.valueOf(productId)).getData();
		return Boolean.TRUE.equals(data);
	}

	public List<StockAlertDTO> stockAlerts(String token) throws IOException, ApiException {
		return many(call(Protocol.OP_ADMIN_LIST_STOCK_ALERTS, token), StockAlertDTO.class);
	}

	public StockAlertDTO stockStatus(String token, long productId) throws IOException, ApiException {
		return one(call(Protocol.OP_ADMIN_GET_STOCK_STATUS, token, Long.valueOf(productId)), StockAlertDTO.class);
	}

	public StockAlertDTO setThreshold(String token, StockThresholdRequest request) throws IOException, ApiException {
		return one(call(Protocol.OP_ADMIN_SET_STOCK_THRESHOLD, token, request), StockAlertDTO.class);
	}

	public StatisticsDTO statistics(String token, StatisticsQuery query) throws IOException, ApiException {
		return one(call(Protocol.OP_ADMIN_GET_STATISTICS, token, query), StatisticsDTO.class);
	}

	public void close() {
		connection.close();
	}

	private Result<?> call(int op, Object... payload) throws IOException, ApiException {
		return connection.call(op, payload);
	}

	private static <T> T one(Result<?> result, Class<T> type) throws ApiException {
		Object data = result.getData();
		if (!type.isInstance(data)) {
			throw new ApiException(ErrorCode.INTERNAL_ERROR, "响应类型不正确");
		}
		return type.cast(data);
	}

	private static <T> List<T> many(Result<?> result, Class<T> type) throws ApiException {
		Object data = result.getData();
		if (!(data instanceof List)) {
			throw new ApiException(ErrorCode.INTERNAL_ERROR, "响应不是列表");
		}
		List<T> rows = new ArrayList<T>();
		for (Object item : (List<?>) data) {
			if (!type.isInstance(item)) {
				throw new ApiException(ErrorCode.INTERNAL_ERROR, "列表元素类型不正确");
			}
			rows.add(type.cast(item));
		}
		return rows;
	}
}
