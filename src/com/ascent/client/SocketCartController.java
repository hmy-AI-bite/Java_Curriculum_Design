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
 * {@link CartController} 的 socket 实现，对应协议 2.4 的 210-214。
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
	 * 协议 2.4 的 214 是<b>原子</b>增量操作：服务端在同一个文件事务里
	 * 读、加减、校验库存并写回，不会出现“先查再 set”被并发覆盖的问题。
	 * 214 不幂等，所以用 {@link SocketConnection#callNoRenew} 关闭自动续期重试。
	 * </p>
	 */
	public List<CartLineDTO> addQuantity(String token, long productId, int quantity)
			throws IOException, ApiException {
		if (quantity <= 0) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "加入购物车的数量必须大于 0");
		}
		return adjustDelta(token, productId, quantity);
	}

	/**
	 * 原子增减（214）：{@code delta} 可为负，结果 0 时服务端移除该行。
	 *
	 * <p>
	 * 用 {@link SocketConnection#callNoRenew} 关闭自动续期重试——214 不幂等，
	 * 重放可能把「加 2」执行成「加 4」。
	 * </p>
	 */
	public List<CartLineDTO> adjustDelta(String token, long productId, int delta)
			throws IOException, ApiException {
		if (delta == 0) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "增减数量不能为 0");
		}
		Result<?> result = connection.callNoRenew(Protocol.OP_ADD_CART_ITEM, token,
				new com.ascent.common.dto.CartDelta(productId, delta));
		return lines(result.getData());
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
