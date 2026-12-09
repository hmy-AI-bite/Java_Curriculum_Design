package com.ascent.common;

/**
 * 客户端/服务端约定的操作码。
 *
 * <p>提示：操作码是协议的一部分，改动必须同时通知前端；
 * 不要复用已有编号，新增功能往后加。</p>
 */
public final class OpCode {

    /** 登录：payload = LoginRequest，data = UserDTO */
    public static final int LOGIN = 1;

    /** 注册：payload = RegisterRequest，data = UserDTO */
    public static final int REGISTER = 2;

    /** 商品列表/搜索：payload = ProductQuery 或 null，data = List<ProductDTO> */
    public static final int LIST_PRODUCTS = 10;

    /** 商品详情：payload = Integer 或 Long productId，data = ProductDTO */
    public static final int GET_PRODUCT = 11;

    /** 创建订单：payload = CreateOrderRequest，data = OrderDTO；必须登录 */
    public static final int CREATE_ORDER = 20;

    /** 我的订单：payload = null，data = List<OrderDTO>；必须登录 */
    public static final int LIST_ORDERS = 21;

    /** 管理员保存商品：payload = ProductDTO（id=0 新增），data = ProductDTO */
    public static final int ADMIN_SAVE_PRODUCT = 30;

    /** 管理员删除商品：payload = Integer 或 Long productId，data = Boolean */
    public static final int ADMIN_DELETE_PRODUCT = 31;

    /** 查看本人购物车；详见 docs/api-business.md。 */
    public static final int GET_CART = 40;

    /** 设置购物车商品绝对数量；零表示删除；详见 docs/api-business.md。 */
    public static final int SET_CART_ITEM = 41;

    /** 清空本人购物车；详见 docs/api-business.md。 */
    public static final int CLEAR_CART = 42;

    /** 整车结算并清空；详见 docs/api-business.md。 */
    public static final int CHECKOUT_CART = 43;

    /** 原子增减购物车：payload = CartDelta，data = List<CartLineDTO>；详见 docs/api-frontend-2.4.md。 */
    public static final int ADD_CART_ITEM = 44;

    /** 申请整单售后退款；详见 docs/api-business.md。 */
    public static final int APPLY_REFUND = 50;

    /** 查看本人售后记录；详见 docs/api-business.md。 */
    public static final int LIST_REFUNDS = 51;

    /** 管理员查看全部售后；详见 docs/api-business.md。 */
    public static final int ADMIN_LIST_REFUNDS = 52;

    /** 管理员审核退款；详见 docs/api-business.md。 */
    public static final int ADMIN_REVIEW_REFUND = 53;

    /** 创建客服工单；详见 docs/api-business.md。 */
    public static final int OPEN_TICKET = 60;

    /** 查看本人客服工单；详见 docs/api-business.md。 */
    public static final int LIST_TICKETS = 61;

    /** 本人或管理员回复工单；详见 docs/api-business.md。 */
    public static final int REPLY_TICKET = 62;

    /** 本人或管理员关闭工单；详见 docs/api-business.md。 */
    public static final int CLOSE_TICKET = 63;

    /** 管理员查看全部工单；详见 docs/api-business.md。 */
    public static final int ADMIN_LIST_TICKETS = 64;

    /** 用户确认收货；参数和返回值见 docs/api-priority.md。 */
    public static final int CONFIRM_RECEIPT = 22;

    /** 查看本人订单详情；管理员可查全部；参数和返回值见 docs/api-priority.md。 */
    public static final int GET_ORDER_DETAIL = 23;

    /** 管理员查看订单列表；参数和返回值见 docs/api-priority.md。 */
    public static final int ADMIN_LIST_ORDERS = 32;

    /** 管理员发货；参数和返回值见 docs/api-priority.md。 */
    public static final int ADMIN_SHIP_ORDER = 33;

    /** 新增或修改本人订单商品评价；参数和返回值见 docs/api-priority.md。 */
    public static final int SAVE_REVIEW = 70;

    /** 公开查询商品评分和分页评价；参数和返回值见 docs/api-priority.md。 */
    public static final int GET_PRODUCT_REVIEWS = 71;

    /** 查询本人评价；参数和返回值见 docs/api-priority.md。 */
    public static final int LIST_MY_REVIEWS = 72;

    /** 管理员回复评价；参数和返回值见 docs/api-priority.md。 */
    public static final int ADMIN_REPLY_REVIEW = 73;

    /** 设置商品库存预警阈值；见 docs/api-priority.md。 */
    public static final int ADMIN_SET_STOCK_THRESHOLD = 80;

    /** 查询当前缺货与低库存商品；见 docs/api-priority.md。 */
    public static final int ADMIN_LIST_STOCK_ALERTS = 81;

    /** 查询商品当前阈值和库存状态；见 docs/api-priority.md。 */
    public static final int ADMIN_GET_STOCK_STATUS = 82;

    /** 查询订单退款记账统计与净销量排行；见 docs/api-priority.md。 */
    public static final int ADMIN_GET_STATISTICS = 90;

    private OpCode() {
        // 工具类不允许实例化
    }
}
