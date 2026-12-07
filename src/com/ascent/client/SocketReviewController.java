package com.ascent.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.ascent.common.dto.ReviewDTO;
import com.ascent.common.dto.ReviewPageDTO;
import com.ascent.common.dto.ReviewQuery;
import com.ascent.common.dto.ReviewReplyRequest;
import com.ascent.common.dto.ReviewRequest;
import com.ascent.shared.ApiException;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;

/** ReviewController 的 socket 实现。 */
public final class SocketReviewController implements ReviewController {

	private final SocketConnection connection;

	/** 连接默认服务器。 */
	public SocketReviewController() {
		this(Protocol.DEFAULT_HOST, Protocol.DEFAULT_PORT);
	}

	/**
	 * 连接指定服务器。
	 *
	 * @param host 地址
	 * @param port 端口
	 */
	public SocketReviewController(String host, int port) {
		connection = new SocketConnection(host, port);
	}

	public ReviewPageDTO list(ReviewQuery query) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_GET_PRODUCT_REVIEWS, query);
		return cast(result.getData(), ReviewPageDTO.class, "评价分页");
	}

	public ReviewDTO save(String token, ReviewRequest request) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_SAVE_REVIEW, token, request);
		return cast(result.getData(), ReviewDTO.class, "评价");
	}

	public List<ReviewDTO> mine(String token) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_LIST_MY_REVIEWS, token);
		return list(result.getData(), ReviewDTO.class);
	}

	public ReviewDTO reply(String token, ReviewReplyRequest request) throws IOException, ApiException {
		Result<?> result = connection.call(Protocol.OP_ADMIN_REPLY_REVIEW, token, request);
		return cast(result.getData(), ReviewDTO.class, "评价");
	}

	public void close() {
		connection.close();
	}

	private static <T> T cast(Object data, Class<T> type, String what) throws ApiException {
		if (data == null) {
			throw new ApiException(ErrorCode.INTERNAL_ERROR, "响应不是" + what);
		}
		if (!type.isInstance(data)) {
			throw new ApiException(ErrorCode.INTERNAL_ERROR, "响应不是" + what);
		}
		return type.cast(data);
	}

	private static <T> List<T> list(Object data, Class<T> type) throws ApiException {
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
