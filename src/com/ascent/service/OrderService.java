package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.CreateOrderRequest;
import com.ascent.common.dto.OrderDTO;
import com.ascent.common.dto.OrderItemDTO;
import com.ascent.dao.OrderDao;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 订单校验与异常转换；客户端提供的名称/价格不参与计算，库存和订单由 DAO 原子写入。 */
public final class OrderService {
    private final OrderDao orderDao;

    public OrderService(OrderDao orderDao) {
        this.orderDao = orderDao;
    }

    /** userId 只能由已验证的 Session/token 提供；合并重复商品时也检查数量溢出。 */
    public OrderDTO create(long userId, CreateOrderRequest request) throws AppException {
        validateUser(userId);
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION, "订单不能为空");
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        try {
            for (OrderItemDTO item : request.getItems()) {
                if (item == null || item.getProductId() <= 0 || item.getQuantity() <= 0) {
                    throw new AppException(ErrorCode.VALIDATION, "商品 ID 和购买数量必须为正整数");
                }
                quantities.merge(item.getProductId(), item.getQuantity(), Math::addExact);
            }
            return orderDao.create(userId, quantities);
        } catch (ArithmeticException e) {
            throw new AppException(ErrorCode.VALIDATION, "订单数量或金额过大", e);
        } catch (SQLException e) {
            throw new AppException(ErrorCode.SERVER_ERROR, "订单创建失败，请稍后重试", e);
        }
    }

    /** 查询指定服务端身份的订单，不提供可由客户端任意选择用户的接口。 */
    public List<OrderDTO> list(long userId) throws AppException {
        validateUser(userId);
        try {
            return orderDao.listByUser(userId);
        } catch (SQLException e) {
            throw new AppException(ErrorCode.SERVER_ERROR, "订单查询失败", e);
        }
    }

    private static void validateUser(long userId) throws AppException {
        if (userId <= 0) throw new AppException(ErrorCode.FORBIDDEN, "请先登录");
    }
}
