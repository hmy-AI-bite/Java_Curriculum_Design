package com.ascent.shared;

/**
 * 协议常量：操作码与规则。
 *
 * <p>
 * 协议帧：客户端先写 {@code int opCode}，再按接口文档约定的
 * 顺序写对象；服务端处理完只回一个 {@link Result}。
 * </p>
 *
 * <p>
 * 操作码分段：100~199 公开，200~299 需要登录，300~399 需要管理员。
 * </p>
 *
 * @author ascent
 * @version 2.4
 */
public final class Protocol {

	/** 协议版本，写进日志和文档，便于排查两端不一致。 */
	public static final String VERSION = "2.4";

	/** 默认服务器地址。 */
	public static final String DEFAULT_HOST = "localhost";

	/** 默认服务器端口。 */
	public static final int DEFAULT_PORT = 5150;

	/** 连接超时（毫秒）。 */
	public static final int CONNECT_TIMEOUT_MILLIS = 3_000;

	/** 读超时（毫秒），超时按网络故障处理。 */
	public static final int READ_TIMEOUT_MILLIS = 10_000;

	/** 查分类：无 payload，返回 {@code List<String>}。 */
	public static final int OP_GET_CATEGORIES = 100;

	/** 按分类查商品：{@code String category}，返回 {@code List<ProductDto>}。 */
	public static final int OP_GET_PRODUCTS = 101;

	/** 登录：{@code String username, String password}，返回 {@code LoginResult}。 */
	public static final int OP_LOGIN = 102;

	/** 注册：{@code String username, String password}，返回 {@code Boolean}。 */
	public static final int OP_REGISTER = 103;

	/** 查全部商品：无 payload，返回 {@code List<ProductDto>}。 */
	public static final int OP_GET_ALL_PRODUCTS = 104;

	/** 搜索商品：{@code String keyword}，返回 {@code List<ProductDto>}。 */
	public static final int OP_SEARCH_PRODUCTS = 105;

	/** 字段搜索：仅 shared.dto.ProductQuery，无 token；返回 List<ProductDto>。 */
	public static final int OP_SEARCH_PRODUCTS_V2 = 107;

	/** 下订单：{@code String token, List<CartItemDto> items}，返回 {@code OrderDto}。 */
	public static final int OP_PLACE_ORDER = 200;

	/** 我的订单：{@code String token}，返回 {@code List<OrderDto>}。 */
	public static final int OP_LIST_ORDERS = 201;

	/** 管理端新增商品：{@code String token, ProductDto product}，返回 {@code ProductDto}。 */
	public static final int OP_ADMIN_CREATE_PRODUCT = 300;

	/** 管理端修改商品：{@code String token, ProductDto product}，返回 {@code Boolean}。 */
	public static final int OP_ADMIN_UPDATE_PRODUCT = 301;

	/** 管理端删除商品：{@code String token, int productId}，返回 {@code Boolean}。 */
	public static final int OP_ADMIN_DELETE_PRODUCT = 302;

	/** 查看本人购物车；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_GET_CART = 210;

	/** 设置购物车商品绝对数量；零表示删除；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_SET_CART_ITEM = 211;

	/** 清空本人购物车；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_CLEAR_CART = 212;

	/** 整车结算并清空；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_CHECKOUT_CART = 213;

	/** 原子增减购物车：String token, CartDelta；返回 List<CartLineDTO>，见 docs/api-frontend-2.4.md。 */
	public static final int OP_ADD_CART_ITEM = 214;

	/** 申请整单售后退款；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_APPLY_REFUND = 220;

	/** 查看本人售后记录；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_LIST_REFUNDS = 221;

	/** 管理员查看全部售后；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_ADMIN_LIST_REFUNDS = 310;

	/** 管理员审核退款；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_ADMIN_REVIEW_REFUND = 311;

	/** 创建客服工单；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_OPEN_TICKET = 230;

	/** 查看本人客服工单；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_LIST_TICKETS = 231;

	/** 本人或管理员回复工单；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_REPLY_TICKET = 232;

	/** 本人或管理员关闭工单；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_CLOSE_TICKET = 233;

	/** 管理员查看全部工单；token 在前，第二参数及返回类型见 docs/api-business.md。 */
	public static final int OP_ADMIN_LIST_TICKETS = 320;

	/** 用户确认收货；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_CONFIRM_RECEIPT = 202;

	/** 查看本人订单详情；管理员可查全部；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_GET_ORDER_DETAIL = 203;

	/** 管理员查看订单列表；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_ADMIN_LIST_ORDERS = 303;

	/** 管理员发货；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_ADMIN_SHIP_ORDER = 304;

	/** 新增或修改本人订单商品评价；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_SAVE_REVIEW = 240;

	/** 公开查询商品评分和分页评价；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_GET_PRODUCT_REVIEWS = 106;

	/** 查询本人评价；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_LIST_MY_REVIEWS = 241;

	/** 管理员回复评价；帧与 DTO 见 docs/api-priority.md。 */
	public static final int OP_ADMIN_REPLY_REVIEW = 330;

	/** 设置商品库存预警阈值；见 docs/api-priority.md。 */
	public static final int OP_ADMIN_SET_STOCK_THRESHOLD = 340;

	/** 查询当前缺货与低库存商品；见 docs/api-priority.md。 */
	public static final int OP_ADMIN_LIST_STOCK_ALERTS = 341;

	/** 查询商品当前阈值和库存状态；见 docs/api-priority.md。 */
	public static final int OP_ADMIN_GET_STOCK_STATUS = 342;

	/** 查询订单退款记账统计与净销量排行；见 docs/api-priority.md。 */
	public static final int OP_ADMIN_GET_STATISTICS = 350;

	/** 工具类不允许实例化。 */
	private Protocol() {
	}

	/**
	 * 是否属于公开接口（不需要登录）。
	 *
	 * @param opCode 操作码
	 * @return 公开接口返回 true
	 */
	public static boolean isPublic(int opCode) {
		return opCode >= 100 && opCode < 200;
	}

	/**
	 * 是否属于登录后接口。
	 *
	 * @param opCode 操作码
	 * @return 需要登录返回 true
	 */
	public static boolean requiresLogin(int opCode) {
		return opCode >= 200 && opCode < 300;
	}

	/**
	 * 是否属于管理员接口。
	 *
	 * @param opCode 操作码
	 * @return 需要管理员权限返回 true
	 */
	public static boolean requiresAdmin(int opCode) {
		return opCode >= 300 && opCode < 400;
	}

	/**
	 * 操作码是否已定义。
	 *
	 * @param opCode 操作码
	 * @return 已定义返回 true
	 */
	public static boolean isKnown(int opCode) {
		return !nameOf(opCode).startsWith("UNKNOWN(");
	}

	/**
	 * 返回操作码对应的名字，用于日志。
	 *
	 * @param opCode 操作码
	 * @return 可读名称
	 */
	public static String nameOf(int opCode) {
		switch (opCode) {
		case OP_GET_CATEGORIES:
			return "GET_CATEGORIES";
		case OP_GET_PRODUCTS:
			return "GET_PRODUCTS";
		case OP_LOGIN:
			return "LOGIN";
		case OP_REGISTER:
			return "REGISTER";
		case OP_GET_ALL_PRODUCTS:
			return "GET_ALL_PRODUCTS";
		case OP_SEARCH_PRODUCTS:
			return "SEARCH_PRODUCTS";
		case OP_SEARCH_PRODUCTS_V2:
			return "SEARCH_PRODUCTS_V2";
		case OP_PLACE_ORDER:
			return "PLACE_ORDER";
		case OP_LIST_ORDERS:
			return "LIST_ORDERS";
		case OP_ADMIN_CREATE_PRODUCT:
			return "ADMIN_CREATE_PRODUCT";
		case OP_ADMIN_UPDATE_PRODUCT:
			return "ADMIN_UPDATE_PRODUCT";
		case OP_ADMIN_DELETE_PRODUCT:
			return "ADMIN_DELETE_PRODUCT";
		case OP_GET_CART: return "GET_CART";
		case OP_SET_CART_ITEM: return "SET_CART_ITEM";
		case OP_ADD_CART_ITEM: return "ADD_CART_ITEM";
		case OP_CLEAR_CART: return "CLEAR_CART";
		case OP_CHECKOUT_CART: return "CHECKOUT_CART";
		case OP_APPLY_REFUND: return "APPLY_REFUND";
		case OP_LIST_REFUNDS: return "LIST_REFUNDS";
		case OP_ADMIN_LIST_REFUNDS: return "ADMIN_LIST_REFUNDS";
		case OP_ADMIN_REVIEW_REFUND: return "ADMIN_REVIEW_REFUND";
		case OP_OPEN_TICKET: return "OPEN_TICKET";
		case OP_LIST_TICKETS: return "LIST_TICKETS";
		case OP_REPLY_TICKET: return "REPLY_TICKET";
		case OP_CLOSE_TICKET: return "CLOSE_TICKET";
		case OP_ADMIN_LIST_TICKETS: return "ADMIN_LIST_TICKETS";
		case OP_CONFIRM_RECEIPT: return "CONFIRM_RECEIPT";
		case OP_GET_ORDER_DETAIL: return "GET_ORDER_DETAIL";
		case OP_ADMIN_LIST_ORDERS: return "ADMIN_LIST_ORDERS";
		case OP_ADMIN_SHIP_ORDER: return "ADMIN_SHIP_ORDER";
		case OP_SAVE_REVIEW: return "SAVE_REVIEW";
		case OP_GET_PRODUCT_REVIEWS: return "GET_PRODUCT_REVIEWS";
		case OP_LIST_MY_REVIEWS: return "LIST_MY_REVIEWS";
		case OP_ADMIN_REPLY_REVIEW: return "ADMIN_REPLY_REVIEW";
		case OP_ADMIN_SET_STOCK_THRESHOLD: return "ADMIN_SET_STOCK_THRESHOLD";
		case OP_ADMIN_LIST_STOCK_ALERTS: return "ADMIN_LIST_STOCK_ALERTS";
		case OP_ADMIN_GET_STOCK_STATUS: return "ADMIN_GET_STOCK_STATUS";
		case OP_ADMIN_GET_STATISTICS: return "ADMIN_GET_STATISTICS";
		default:
			return "UNKNOWN(" + opCode + ")";
		}
	}
}
