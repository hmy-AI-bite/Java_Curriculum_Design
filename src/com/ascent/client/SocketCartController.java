package com.ascent.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.ascent.common.dto.CartLineDTO;
import com.ascent.common.dto.OrderItemDTO;
import com.ascent.shared.ApiException;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;
import com.ascent.shared.dto.OrderDto;

/**
 * {@link CartController} 的 socket 实现，对应协议 2.1 的 210-213。
 *
 * @author ascent
 * @version 2.1
 */
public class SocketCartController implements CartController {

	/** 连接。 */
	private final SocketConnection connection;

	/**
	 * 连接默认服务器。
	 */
	public SocketCartController() {
		this(Protocol.DEFAULT_HOST, Protocol.DEFAULT_PORT);
	}

	/**
	 * 连接指定服务器。
	 *
	 * @param host 地址
	 * @param port 端口
	 */
	public SocketCartController(String host, int port) {
		connection = new SocketConnection(host, port);
	}

	public List<CartLineDTO> list(String token) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_GET_CART, token);
		return lines(result.getData());
	}

	public List<CartLineDTO> set(String token, long productId, int quantity)
			throws IOException, ApiException {
		if (quantity < 0) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "数量不能为负数");
		}
		Result<?> result = connection.call(Protocol.OP_SET_CART_ITEM, token,
				new OrderItemDTO(productId, quantity));
		return lines(result.getData());
	}

	public List<CartLineDTO> addOne(String token, long productId) throws IOException, ApiException {
		return addQuantity(token, productId, 1);
	}

	/**
	 * 增加指定数量。
	 *
	 * <p>
	 * 协议 2.3 没有增量操作码，这里“先查再 set 绝对值”。后端将来补
	 * {@code 214 ADD_CART_ITEM(productId, delta)} 时，只改这个方法即可。
	 * </p>
	 */
	public List<CartLineDTO> addQuantity(String token, long productId, int quantity)
			throws IOException, ApiException {
		if (quantity <= 0) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "加入购物车的数量必须大于 0");
		}
		int current = 0;
		for (CartLineDTO line : list(token)) {
			if (line.getProductId() == productId) {
				current = line.getQuantity();
			}
		}
		return set(token, productId, current + quantity);
	}

	public boolean clear(String token) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_CLEAR_CART, token);
		return Boolean.TRUE.equals(result.getData());
	}

	public OrderDto checkout(String token) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_CHECKOUT_CART, token);
		return SocketConnection.require(result.getData(), OrderDto.class);
	}

	public void close() {
		connection.close();
	}

	/**
	 * 连接是否可用。
	 *
	 * @return 可用返回 true
	 */
	public boolean isConnected() {
		return connection.isConnected();
	}

	/**
	 * 把响应数据转成购物车列表。
	 *
	 * @param data 响应数据
	 * @return 购物车行
	 * @throws ApiException 类型不符
	 */
	@SuppressWarnings("unchecked")
	private static List<CartLineDTO> lines(Object data) throws ApiException {
		if (!(data instanceof List)) {
			throw new ApiException(ErrorCode.INTERNAL_ERROR, "响应不是购物车列表");
		}
		List<CartLineDTO> lines = new ArrayList<CartLineDTO>();
		for (Object row : (List<Object>) data) {
			if (!(row instanceof CartLineDTO)) {
				throw new ApiException(ErrorCode.INTERNAL_ERROR,
						"购物车行类型不正确：" + (row == null ? "null" : row.getClass().getName()));
			}
			lines.add((CartLineDTO) row);
		}
		return lines;
	}
}
