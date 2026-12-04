package com.ascent.server;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.OpCode;
import com.ascent.common.dto.LoginRequest;
import com.ascent.common.dto.RegisterRequest;
import com.ascent.common.dto.UserDTO;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.ProductQuery;
import com.ascent.common.dto.CreateOrderRequest;
import com.ascent.common.protocol.Request;
import com.ascent.common.protocol.Response;
import com.ascent.service.AuthService;
import com.ascent.service.ProductService;
import com.ascent.service.OrderService;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 请求分发器：把操作码翻译成 Service 调用。
 *
 * <p>商品查询允许未登录访问；订单使用服务端会话的用户 ID；商品写操作仅管理员可用。</p>
 *
 * <p>异常处理原则：业务异常返回可读 message；
 * 未知异常只返回“服务器内部错误”，堆栈写日志。</p>
 */
public final class RequestDispatcher {

    private static final Logger LOG = Logger.getLogger(RequestDispatcher.class.getName());

    private final AuthService authService;
    private final ProductService productService;
    private final OrderService orderService;
    private final CustomerOperations customerOperations;

    public RequestDispatcher(AuthService authService, ProductService productService, OrderService orderService, CustomerOperations customerOperations) {
        this.authService = authService;
        this.productService = productService;
        this.orderService = orderService;
        this.customerOperations = customerOperations;
    }

    public Response dispatch(Request request, ClientSession session) {
        if (request == null || session == null) {
            return Response.error(ErrorCode.VALIDATION, "请求和会话不能为空");
        }

        try {
            if (CustomerOperations.supports(request.getOp())) {
                if (!CustomerOperations.isPublic(request.getOp())) requireLogin(session);
                return Response.ok(customerOperations.invoke(request.getOp(), request.getPayload(), session.getUser()));
            }
            switch (request.getOp()) {
                case OpCode.LOGIN:
                    return handleLogin(request.getPayload(), session);
                case OpCode.REGISTER:
                    return handleRegister(request.getPayload());
                case OpCode.LIST_PRODUCTS:
                    return Response.ok(productService.list(request.getPayload() == null ? null
                            : payload(request.getPayload(), ProductQuery.class)));
                case OpCode.GET_PRODUCT:
                    return Response.ok(productService.get(productId(request.getPayload())));
                case OpCode.CREATE_ORDER:
                    requireLogin(session);
                    return Response.ok("下单成功", orderService.create(session.getUser().getId(),
                            payload(request.getPayload(), CreateOrderRequest.class)));
                case OpCode.LIST_ORDERS:
                    requireLogin(session);
                    if (request.getPayload() != null) {
                        throw new AppException(ErrorCode.VALIDATION, "查询本人订单不接受参数");
                    }
                    return Response.ok(orderService.list(session.getUser().getId()));
                case OpCode.ADMIN_SAVE_PRODUCT:
                    requireAdmin(session);
                    return Response.ok(productService.save(payload(request.getPayload(), ProductDTO.class)));
                case OpCode.ADMIN_DELETE_PRODUCT:
                    requireAdmin(session);
                    return Response.ok(productService.delete(productId(request.getPayload())));
                default:
                    return Response.error(ErrorCode.NOT_IMPLEMENTED,
                            "不支持的操作码: " + request.getOp());
            }
        } catch (AppException e) {
            if (e.getCode() == ErrorCode.SERVER_ERROR) {
                LOG.log(Level.SEVERE, "处理操作码 " + request.getOp() + " 失败", e);
            }
            return Response.error(e.getCode(), e.getMessage());
        } catch (ClassCastException e) {
            return Response.error(ErrorCode.VALIDATION, "请求参数类型不正确");
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "处理操作码 " + request.getOp() + " 失败", e);
            return Response.error(ErrorCode.SERVER_ERROR, "服务器内部错误");
        }
    }

    private Response handleLogin(Object payload, ClientSession session) throws AppException {
        // 重新登录先清除旧身份，失败时不能沿用之前的管理员会话。
        session.logout();
        if (!(payload instanceof LoginRequest)) {
            return Response.error(ErrorCode.VALIDATION, "登录参数类型不正确");
        }
        UserDTO user = authService.login((LoginRequest) payload);
        session.login(user);
        return Response.ok(user);
    }

    private Response handleRegister(Object payload) throws AppException {
        if (!(payload instanceof RegisterRequest)) {
            return Response.error(ErrorCode.VALIDATION, "注册参数类型不正确");
        }
        UserDTO user = authService.register((RegisterRequest) payload);
        return Response.ok("注册成功", user);
    }

    private static <T> T payload(Object value, Class<T> type) throws AppException {
        if (!type.isInstance(value)) throw new AppException(ErrorCode.VALIDATION, "请求参数类型不正确");
        return type.cast(value);
    }

    private static long productId(Object value) throws AppException {
        // 兼容原接口中的 Integer，同时支持 DTO 和文件记录使用的 long ID。
        if (!(value instanceof Integer) && !(value instanceof Long)) {
            throw new AppException(ErrorCode.VALIDATION, "商品 ID 必须为 Integer 或 Long");
        }
        return ((Number) value).longValue();
    }

    private static void requireLogin(ClientSession session) throws AppException {
        if (!session.isLoggedIn()) throw new AppException(ErrorCode.FORBIDDEN, "请先登录");
    }

    private static void requireAdmin(ClientSession session) throws AppException {
        if (!session.isAdmin()) throw new AppException(ErrorCode.FORBIDDEN, "仅管理员可执行此操作");
    }
}
