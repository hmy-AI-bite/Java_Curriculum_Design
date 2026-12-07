package com.ascent.client;

import java.io.IOException;
import java.util.List;

import com.ascent.common.dto.OpenTicketRequest;
import com.ascent.common.dto.OrderDetailDTO;
import com.ascent.common.dto.RefundDTO;
import com.ascent.common.dto.RefundRequest;
import com.ascent.common.dto.RefundReviewRequest;
import com.ascent.common.dto.ShipOrderRequest;
import com.ascent.common.dto.StatisticsDTO;
import com.ascent.common.dto.StatisticsQuery;
import com.ascent.common.dto.StockAlertDTO;
import com.ascent.common.dto.StockThresholdRequest;
import com.ascent.common.dto.TicketDTO;
import com.ascent.common.dto.TicketReplyRequest;
import com.ascent.shared.ApiException;
import com.ascent.common.dto.OrderDTO;
import com.ascent.shared.dto.ProductDto;

/** 售后、工单、管理端（220/221/310/311、230-233/320、300-304、340-342、350）。 */
public interface SupportController {

	/** 申请售后。 */
	RefundDTO applyRefund(String token, RefundRequest request) throws IOException, ApiException;

	/** 我的售后。 */
	List<RefundDTO> myRefunds(String token) throws IOException, ApiException;

	/** 管理员查看全部售后。 */
	List<RefundDTO> allRefunds(String token) throws IOException, ApiException;

	/** 管理员审核售后。 */
	RefundDTO reviewRefund(String token, RefundReviewRequest request) throws IOException, ApiException;

	/** 提交工单。 */
	TicketDTO openTicket(String token, OpenTicketRequest request) throws IOException, ApiException;

	/** 我的工单。 */
	List<TicketDTO> myTickets(String token) throws IOException, ApiException;

	/** 回复工单（用户与管理员共用）。 */
	TicketDTO replyTicket(String token, TicketReplyRequest request) throws IOException, ApiException;

	/** 关闭工单。 */
	TicketDTO closeTicket(String token, long ticketId) throws IOException, ApiException;

	/** 管理员查看全部工单。 */
	List<TicketDTO> allTickets(String token) throws IOException, ApiException;

	/** 管理员查看全部订单。 */
	List<OrderDTO> allOrders(String token) throws IOException, ApiException;

	/** 管理员发货。 */
	OrderDetailDTO shipOrder(String token, ShipOrderRequest request) throws IOException, ApiException;

	/** 新增或更新商品：id 为 0 时新增。 */
	ProductDto saveProduct(String token, ProductDto product) throws IOException, ApiException;

	/** 删除商品。 */
	boolean deleteProduct(String token, int productId) throws IOException, ApiException;

	/** 库存预警列表。 */
	List<StockAlertDTO> stockAlerts(String token) throws IOException, ApiException;

	/** 单个商品库存等级。 */
	StockAlertDTO stockStatus(String token, long productId) throws IOException, ApiException;

	/** 设置库存阈值。 */
	StockAlertDTO setThreshold(String token, StockThresholdRequest request) throws IOException, ApiException;

	/** 经营统计。 */
	StatisticsDTO statistics(String token, StatisticsQuery query) throws IOException, ApiException;

	/** 关闭连接。 */
	void close();
}
