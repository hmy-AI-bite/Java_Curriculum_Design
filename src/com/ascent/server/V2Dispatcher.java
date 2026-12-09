package com.ascent.server;

import com.ascent.common.AppException;
import com.ascent.common.Role;
import com.ascent.common.dto.CreateOrderRequest;
import com.ascent.common.dto.LoginRequest;
import com.ascent.common.dto.OrderDTO;
import com.ascent.common.dto.OrderItemDTO;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.ProductQuery;
import com.ascent.common.dto.RegisterRequest;
import com.ascent.common.dto.UserDTO;
import com.ascent.service.AuthService;
import com.ascent.service.OrderService;
import com.ascent.service.ProductService;
import com.ascent.shared.ApiException;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;
import com.ascent.shared.dto.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 前端 v2 契约适配层。业务规则仍由同一组 Service/DAO 执行。 */
public final class V2Dispatcher {
    private static final Logger LOG = Logger.getLogger(V2Dispatcher.class.getName());
    private final AuthService auth;
    private final ProductService products;
    private final OrderService orders;
    private final TokenSessions sessions;
    private final CustomerOperations customerOperations;

    public V2Dispatcher(AuthService auth, ProductService products, OrderService orders, TokenSessions sessions, CustomerOperations customerOperations) {
        this.auth = auth;
        this.products = products;
        this.orders = orders;
        this.sessions = sessions;
        this.customerOperations = customerOperations;
    }

    /** -1 表示未知操作；不能猜测其参数数量，Handler 返回错误后关闭连接。 */
    public static int payloadCount(int op) {
        int business = CustomerOperations.commonOp(op);
        if (business >= 0) return (CustomerOperations.isPublic(business) ? 0 : 1)
                + (CustomerOperations.hasPayload(business) ? 1 : 0);
        switch (op) {
            case Protocol.OP_GET_CATEGORIES:
            case Protocol.OP_GET_ALL_PRODUCTS: return 0;
            case Protocol.OP_GET_PRODUCTS:
            case Protocol.OP_SEARCH_PRODUCTS:
            case Protocol.OP_SEARCH_PRODUCTS_V2:
            case Protocol.OP_LIST_ORDERS: return 1;
            case Protocol.OP_LOGIN:
            case Protocol.OP_REGISTER:
            case Protocol.OP_PLACE_ORDER:
            case Protocol.OP_ADMIN_CREATE_PRODUCT:
            case Protocol.OP_ADMIN_UPDATE_PRODUCT:
            case Protocol.OP_ADMIN_DELETE_PRODUCT: return 2;
            default: return -1;
        }
    }

    /**
     * Handler 先完整读取已知操作的参数，再在此检查类型和权限；
     * 即使鉴权失败也不会遗留参数，所以下一请求仍能正确分帧。
     */
    public Result<?> dispatch(int op, Object... args) {
        String token = null;
        try {
            int count = payloadCount(op);
            if (count < 0) return Result.fail(ErrorCode.UNKNOWN_OP, "不支持的操作码: " + op);
            if (args == null || args.length != count) throw validation("请求参数数量不正确");
            UserDTO user = null;
            if (Protocol.requiresLogin(op) || Protocol.requiresAdmin(op)) {
                token = args[0] instanceof String ? (String) args[0] : null;
                user = sessions.find(token);
                if (user == null) throw new ApiException(ErrorCode.UNAUTHENTICATED, "请重新登录");
                if (Protocol.requiresAdmin(op) && user.getRole() != Role.ADMIN) {
                    throw new ApiException(ErrorCode.PERMISSION_DENIED, "仅管理员可执行此操作");
                }
            }
            Object data;
            int business = CustomerOperations.commonOp(op);
            if (business >= 0) {
                Object payload = CustomerOperations.hasPayload(business) ? args[CustomerOperations.isPublic(business) ? 0 : 1] : null;
                data = customerOperations.invoke(business, payload, user);
                if (data instanceof OrderDTO) data = order((OrderDTO) data);
            } else switch (op) {
                case Protocol.OP_GET_CATEGORIES:
                    TreeSet<String> categories = new TreeSet<>();
                    for (ProductDTO p : products.list(null)) {
                        if (p.getCategory() != null && !p.getCategory().isEmpty()) categories.add(p.getCategory());
                    }
                    data = new ArrayList<>(categories);
                    break;
                case Protocol.OP_GET_PRODUCTS:
                    data = productList(new ProductQuery(null, text(args[0])));
                    break;
                case Protocol.OP_GET_ALL_PRODUCTS:
                    data = productList(null);
                    break;
                case Protocol.OP_SEARCH_PRODUCTS:
                    data = productList(new ProductQuery(text(args[0]), null));
                    break;
                case Protocol.OP_SEARCH_PRODUCTS_V2:
                    if (!(args[0] instanceof com.ascent.shared.dto.ProductQuery))
                        throw validation("搜索参数必须为 shared.dto.ProductQuery");
                    com.ascent.shared.dto.ProductQuery query = (com.ascent.shared.dto.ProductQuery) args[0];
                    data = productList(new ProductQuery(query.getKeyword(), null, query.getField()));
                    break;
                case Protocol.OP_LOGIN:
                    UserDTO logged = auth.login(new LoginRequest(text(args[0]), text(args[1])));
                    data = new LoginResult(sessions.issue(logged), new UserDto(Math.toIntExact(logged.getId()),
                            logged.getUsername(), logged.getRole() == Role.ADMIN ? 1 : 0));
                    break;
                case Protocol.OP_REGISTER:
                    auth.register(new RegisterRequest(text(args[0]), text(args[1])));
                    data = Boolean.TRUE;
                    break;
                case Protocol.OP_PLACE_ORDER:
                    data = order(orders.create(user.getId(), cart(args[1])));
                    break;
                case Protocol.OP_LIST_ORDERS:
                    List<OrderDto> history = new ArrayList<>();
                    for (OrderDTO o : orders.list(user.getId())) history.add(order(o));
                    data = history;
                    break;
                case Protocol.OP_ADMIN_CREATE_PRODUCT:
                case Protocol.OP_ADMIN_UPDATE_PRODUCT:
                    if (!(args[1] instanceof ProductDto)) throw validation("商品参数类型不正确");
                    ProductDto p = (ProductDto) args[1];
                    if ((op == Protocol.OP_ADMIN_CREATE_PRODUCT && p.getId() != 0)
                            || (op == Protocol.OP_ADMIN_UPDATE_PRODUCT && p.getId() <= 0)) {
                        throw validation("新增时 ID 必须为 0，更新时 ID 必须为正整数");
                    }
                    if (p.getPrice() == null) throw validation("商品单价不能为空");
                    ProductDTO saved = products.save(new ProductDTO(p.getId(), p.getName(), p.getCas(),
                            p.getStructure(), p.getFormula(), p.getPrice().movePointRight(2).longValueExact(),
                            p.getStock(), p.getCategory(), p.getSpec()));
                    data = op == Protocol.OP_ADMIN_CREATE_PRODUCT ? product(saved) : Boolean.TRUE;
                    break;
                case Protocol.OP_ADMIN_DELETE_PRODUCT:
                    if (!(args[1] instanceof Integer)) throw validation("商品 ID 必须为 Integer");
                    data = products.delete((Integer) args[1]);
                    break;
                default:
                    return Result.fail(ErrorCode.UNKNOWN_OP, "不支持的操作码: " + op);
            }
            if (token != null) sessions.renew(token);
            return Result.ok(data);
        } catch (ApiException e) {
            return Result.fail(e.getErrorCode(), e.getMessage());
        } catch (AppException e) {
            if (e.getCode() == com.ascent.common.ErrorCode.SERVER_ERROR) LOG.log(Level.SEVERE, "v2 文件读写失败", e);
            return Result.fail(errorCode(op, e), e.getMessage());
        } catch (ArithmeticException e) {
            return Result.fail(ErrorCode.VALIDATION_ERROR, "金额须精确到分，且金额和 ID 不得超出范围");
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "处理 v2 操作码 " + op + " 失败", e);
            return Result.fail(ErrorCode.INTERNAL_ERROR, "服务器内部错误");
        }
    }

    private List<ProductDto> productList(ProductQuery query) throws AppException {
        List<ProductDto> result = new ArrayList<>();
        for (ProductDTO p : products.list(query)) result.add(product(p));
        return result;
    }

    private static ProductDto product(ProductDTO p) {
        ProductDto dto = new ProductDto();
        dto.setId(Math.toIntExact(p.getId()));
        dto.setName(p.getName());
        dto.setCas(p.getCas());
        dto.setStructure(p.getImage());
        dto.setFormula(p.getFormula());
        dto.setSpec(p.getSpec());
        dto.setPrice(BigDecimal.valueOf(p.getPriceCents(), 2));
        dto.setStock(p.getStock());
        dto.setCategory(p.getCategory());
        return dto;
    }

    private static OrderDto order(OrderDTO o) {
        OrderDto dto = new OrderDto();
        dto.setId(Math.toIntExact(o.getId()));
        dto.setStatus(o.getStatus());
        dto.setUserId(Math.toIntExact(o.getUserId()));
        // 时间 + 文件记录递增主键：稳定且唯一，避免只用毫秒时间时发生碰撞。
        dto.setOrderNo(o.getCreatedAt().replaceAll("[- :T]", "") + "-" + o.getId());
        dto.setCreatedAt(o.getCreatedAt().replace(' ', 'T'));
        dto.setTotalAmount(BigDecimal.valueOf(o.getTotalCents(), 2));
        List<OrderLineDto> lines = new ArrayList<>();
        for (OrderItemDTO item : o.getItems()) {
            lines.add(new OrderLineDto(Math.toIntExact(item.getProductId()), item.getProductName(),
                    BigDecimal.valueOf(item.getUnitPriceCents(), 2), item.getQuantity()));
        }
        dto.setLines(lines);
        return dto;
    }

    private static CreateOrderRequest cart(Object value) throws ApiException {
        if (!(value instanceof List<?>)) throw validation("购物车参数必须为 List<CartItemDto>");
        List<?> cart = (List<?>) value;
        if (cart.isEmpty()) throw new ApiException(ErrorCode.EMPTY_CART, "购物车不能为空");
        List<OrderItemDTO> items = new ArrayList<>();
        for (Object row : cart) {
            if (!(row instanceof CartItemDto)) throw validation("购物车明细类型不正确");
            CartItemDto item = (CartItemDto) row;
            // 不向业务层传递展示名称/单价，避免客户端改价和污染历史快照。
            items.add(new OrderItemDTO(item.getProductId(), item.getQuantity()));
        }
        return new CreateOrderRequest(items);
    }

    private static String text(Object value) throws ApiException {
        if (value != null && !(value instanceof String)) throw validation("请求参数必须为字符串");
        return (String) value;
    }

    private static ApiException validation(String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR, message);
    }

    private static String errorCode(int op, AppException e) {
        switch (e.getCode()) {
            case com.ascent.common.ErrorCode.AUTH_FAILED: return ErrorCode.AUTH_FAILED;
            case com.ascent.common.ErrorCode.FORBIDDEN: return ErrorCode.PERMISSION_DENIED;
            case com.ascent.common.ErrorCode.NOT_FOUND:
                return CustomerOperations.commonOp(op) >= 0 ? ErrorCode.NOT_FOUND : ErrorCode.PRODUCT_NOT_FOUND;
            case com.ascent.common.ErrorCode.STOCK_NOT_ENOUGH: return ErrorCode.STOCK_NOT_ENOUGH;
            case com.ascent.common.ErrorCode.SERVER_ERROR: return ErrorCode.DB_ERROR;
            default:
                return op == Protocol.OP_REGISTER && "用户名已存在".equals(e.getMessage())
                        ? ErrorCode.USER_EXISTS : ErrorCode.VALIDATION_ERROR;
        }
    }
}
