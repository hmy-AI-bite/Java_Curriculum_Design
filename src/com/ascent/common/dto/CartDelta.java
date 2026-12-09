package com.ascent.common.dto;

import java.io.Serializable;

/**
 * 购物车增量参数（协议 214）。
 *
 * <p>
 * {@code delta} 为正表示增加、为负表示减少；结果为 0 时移除该行。
 * 服务端在同一个文件事务里读取、加减、校验库存并写回，避免并发覆盖；
 * 该操作不是幂等的，网络结果不确定时应先重新查询购物车。
 * </p>
 *
 * @author ascent
 * @version 2.4
 */
public final class CartDelta implements Serializable {

	private static final long serialVersionUID = 1L;

	/** 商品 ID。 */
	private final long productId;

	/** 增减数量，不能为 0。 */
	private final int delta;

	/**
	 * 构造。
	 *
	 * @param productId 商品 ID
	 * @param delta     增减数量
	 */
	public CartDelta(long productId, int delta) {
		this.productId = productId;
		this.delta = delta;
	}

	/**
	 * 商品 ID。
	 *
	 * @return 商品 ID
	 */
	public long getProductId() {
		return productId;
	}

	/**
	 * 增减数量。
	 *
	 * @return 数量
	 */
	public int getDelta() {
		return delta;
	}

	public String toString() {
		return "CartDelta[productId=" + productId + ", delta=" + delta + "]";
	}
}
