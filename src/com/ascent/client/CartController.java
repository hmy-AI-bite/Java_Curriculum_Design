package com.ascent.client;

import java.io.IOException;
import java.util.List;

import com.ascent.common.dto.CartLineDTO;
import com.ascent.shared.ApiException;
import com.ascent.shared.dto.OrderDto;

/**
 * 服务端购物车控制器。<b>所有方法都是阻塞的</b>，调用方负责放进后台线程。
 *
 * <p>
 * 购物车保存在服务端（协议 2.1 的 210-213），同一账号换机器、重启客户端都不会丢；
 * 数量是绝对值，重复提交不会翻倍。客户端只负责展示，单价与库存以服务端返回为准。
 * </p>
 *
 * @author ascent
 * @version 2.1
 */
public interface CartController {

	/**
	 * 查询购物车。
	 *
	 * @param token 会话令牌
	 * @return 购物车行，按加入顺序；商品被删除时 {@code product} 为 null
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败，如未登录
	 */
	List<CartLineDTO> list(String token) throws IOException, ApiException;

	/**
	 * 设置某商品的数量（绝对值）。数量为 0 表示从购物车移除。
	 *
	 * @param token     会话令牌
	 * @param productId 商品主键
	 * @param quantity  目标数量，不能为负
	 * @return 修改后的购物车
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败，如库存不足
	 */
	List<CartLineDTO> set(String token, long productId, int quantity)
			throws IOException, ApiException;

	/**
	 * 把某商品的数量加一。已存在时在原数量上累加。
	 *
	 * @param token     会话令牌
	 * @param productId 商品主键
	 * @return 修改后的购物车
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败，如库存不足
	 */
	List<CartLineDTO> addOne(String token, long productId) throws IOException, ApiException;

	/**
	 * 给某商品增加指定数量（在购物车现有数量上累加），供详情页“买 N 件”使用。
	 *
	 * <p>
	 * 协议 2.3 没有“增量”操作码，这里用“先查再 set 绝对值”两步实现；
	 * 如果后端以后提供 {@code 214 ADD_CART_ITEM(productId, delta)}，
	 * 只需替换 {@link SocketCartController#addQuantity} 的实现。
	 * </p>
	 *
	 * @param token     会话令牌
	 * @param productId 商品主键
	 * @param quantity  要增加的数量，必须为正
	 * @return 修改后的购物车
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败，如库存不足
	 */
	List<CartLineDTO> addQuantity(String token, long productId, int quantity)
			throws IOException, ApiException;

	/**
	 * 原子增减某商品的购物车数量（协议 2.4 的 214）。
	 *
	 * <p>
	 * {@code delta} 为正表示增加、为负表示减少，不能为 0；结果为 0 时服务端移除该行。
	 * 与 {@link #set} 不同，这里由服务端在同一事务内读改写，不会覆盖并发修改；
	 * 但 214 不幂等，网络异常后应先查询再重试。
	 * </p>
	 *
	 * @param token     会话令牌
	 * @param productId 商品主键
	 * @param delta     增减数量，不能为 0
	 * @return 修改后的购物车
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败，如库存不足
	 */
	List<CartLineDTO> adjustDelta(String token, long productId, int delta)
			throws IOException, ApiException;

	/**
	 * 清空购物车。
	 *
	 * @param token 会话令牌
	 * @return 清空成功返回 true
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败
	 */
	boolean clear(String token) throws IOException, ApiException;

	/**
	 * 结算购物车：扣库存、生成订单、清空购物车，三步同一次提交。
	 *
	 * @param token 会话令牌
	 * @return 生成的订单
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败，如库存不足、购物车为空
	 */
	OrderDto checkout(String token) throws IOException, ApiException;

	/**
	 * 关闭底层连接。窗口关闭时必须调用。
	 */
	void close();
}
