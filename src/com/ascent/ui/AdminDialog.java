package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.AbstractTableModel;

import com.ascent.client.ProductController;
import com.ascent.client.ReviewController;
import com.ascent.client.Session;
import com.ascent.client.SupportController;
import com.ascent.common.dto.OrderDetailDTO;
import com.ascent.common.dto.ProductReviewDTO;
import com.ascent.common.dto.ProductSalesDTO;
import com.ascent.common.dto.RefundDTO;
import com.ascent.common.dto.RefundReviewRequest;
import com.ascent.common.dto.ReviewPageDTO;
import com.ascent.common.dto.ReviewQuery;
import com.ascent.common.dto.ReviewReplyRequest;
import com.ascent.common.dto.ShipOrderRequest;
import com.ascent.common.dto.StatisticsDTO;
import com.ascent.common.dto.StatisticsQuery;
import com.ascent.common.dto.StockAlertDTO;
import com.ascent.common.dto.StockThresholdRequest;
import com.ascent.common.dto.TicketDTO;
import com.ascent.common.dto.TicketMessageDTO;
import com.ascent.common.dto.TicketReplyRequest;
import com.ascent.common.dto.OrderDTO;
import com.ascent.shared.dto.ProductDto;

/** 管理后台：商品/订单/库存/统计/售后/工单（需管理员权限）。 */
@SuppressWarnings("serial")
public final class AdminDialog extends JDialog {

	private final Session session;
	private final SupportController support;
	private final ProductController products;
	private final ReviewController reviews;

	private final ProductTableModel productModel = new ProductTableModel();
	private final OrderTableModel orderModel = new OrderTableModel();
	private final StockTableModel stockModel = new StockTableModel();
	private final RefundTableModel refundModel = new RefundTableModel();
	private final TicketTableModel ticketModel = new TicketTableModel();
	private final ReviewTableModel reviewModel = new ReviewTableModel();
	private final JTable productTable = new JTable(productModel);
	private final JTable orderTable = new JTable(orderModel);
	private final JTable stockTable = new JTable(stockModel);
	private final JTable refundTable = new JTable(refundModel);
	private final JTable ticketTable = new JTable(ticketModel);
	private final JTable reviewTable = new JTable(reviewModel);
	private final JTextField reviewProductField = new JTextField("1", 6);
	private final JTextField fromField = new JTextField(9);
	private final JTextField toField = new JTextField(9);
	private final JTextArea statsArea = new JTextArea(12, 60);
	private final JLabel statusLabel = new JLabel(" ");

	/**
	 * 构造。
	 *
	 * @param owner    父窗口
	 * @param session  会话（必须是管理员）
	 * @param support  管理端控制器
	 * @param products 商品控制器（用于读取全部商品）
	 * @param reviews  评价控制器（用于回复评价）
	 */
	public AdminDialog(Frame owner, Session session, SupportController support, ProductController products,
			ReviewController reviews) {
		super(owner, "管理后台", true);
		this.session = session;
		this.support = support;
		this.products = products;
		this.reviews = reviews;
		buildGui();
		setSize(980, 620);
		setMinimumSize(new Dimension(860, 520));
		setLocationRelativeTo(owner);
		loadProducts();
		loadOrders();
		loadStock();
		loadRefunds();
		loadTickets();
		loadReviews();
	}

	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 8));
		root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

		JLabel title = new JLabel("管理后台");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		root.add(title, BorderLayout.NORTH);

		JTabbedPane tabs = new JTabbedPane();
		tabs.addTab("商品管理", buildProductTab());
		tabs.addTab("订单发货", buildOrderTab());
		tabs.addTab("库存预警", buildStockTab());
		tabs.addTab("经营统计", buildStatisticsTab());
		tabs.addTab("售后审核", buildRefundTab());
		tabs.addTab("工单处理", buildTicketTab());
		tabs.addTab("评价管理", buildReviewTab());
		root.add(tabs, BorderLayout.CENTER);

		JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		JButton close = new JButton("关闭");
		UiTheme.polish(close);
		close.addActionListener(e -> setVisible(false));
		footer.add(statusLabel);
		footer.add(close);
		root.add(footer, BorderLayout.SOUTH);
		setContentPane(root);
	}

	/* ---------------- 商品 ---------------- */

	private JPanel buildProductTab() {
		prepareTable(productTable);
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		panel.add(new JScrollPane(productTable), BorderLayout.CENTER);
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		JButton add = button("新增商品", e -> editProduct(null));
		JButton edit = button("编辑", e -> editProduct(selectedProduct()));
		JButton delete = button("删除", e -> deleteProduct());
		JButton refresh = button("刷新", e -> loadProducts());
		actions.add(add);
		actions.add(edit);
		actions.add(delete);
		actions.add(refresh);
		panel.add(actions, BorderLayout.SOUTH);
		return panel;
	}

	private void loadProducts() {
		AsyncRunner.run(new AsyncRunner.Task<List<ProductDto>>() {
			public List<ProductDto> run() throws Exception {
				// 管理端没有单独的“全部商品”接口，复用公开列表
				return products.loadProducts(null);
			}
		}, new AsyncRunner.Success<List<ProductDto>>() {
			public void run(List<ProductDto> rows) {
				productModel.setRows(rows);
				statusLabel.setText("商品 " + productModel.getRowCount() + " 条");
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("商品加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private ProductDto selectedProduct() {
		int row = productTable.getSelectedRow();
		return row < 0 ? null : productModel.row(row);
	}

	private void editProduct(ProductDto existing) {
		JTextField name = new JTextField(existing == null ? "" : existing.getName(), 16);
		JTextField cas = new JTextField(existing == null ? "" : existing.getCas(), 16);
		JTextField spec = new JTextField(existing == null ? "" : existing.getSpec(), 10);
		JTextField price = new JTextField(existing == null || existing.getPrice() == null ? "0.00"
				: existing.getPrice().toPlainString(), 8);
		JTextField stock = new JTextField(existing == null ? "0" : String.valueOf(existing.getStock()), 6);
		JTextField category = new JTextField(existing == null ? "" : existing.getCategory(), 10);
		JTextField formula = new JTextField(existing == null ? "" : existing.getFormula(), 12);
		JTextField structure = new JTextField(existing == null ? "" : existing.getStructure(), 16);
		JPanel form = new JPanel(new GridLayout(0, 2, 6, 4));
		form.add(new JLabel("名称"));
		form.add(name);
		form.add(new JLabel("CAS 号"));
		form.add(cas);
		form.add(new JLabel("规格"));
		form.add(spec);
		form.add(new JLabel("价格（元）"));
		form.add(price);
		form.add(new JLabel("库存"));
		form.add(stock);
		form.add(new JLabel("分类"));
		form.add(category);
		form.add(new JLabel("分子式"));
		form.add(formula);
		form.add(new JLabel("结构图路径"));
		form.add(structure);
		int choice = JOptionPane.showConfirmDialog(this, form, existing == null ? "新增商品" : "编辑商品",
				JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		if (choice != JOptionPane.OK_OPTION) {
			return;
		}
		ProductDto product = new ProductDto();
		product.setId(existing == null ? 0 : existing.getId());
		product.setName(name.getText().trim());
		product.setCas(cas.getText().trim());
		product.setSpec(spec.getText().trim());
		product.setStock(parseInt(stock.getText(), 0));
		product.setCategory(category.getText().trim());
		product.setFormula(formula.getText().trim());
		product.setStructure(structure.getText().trim());
		try {
			product.setPrice(new BigDecimal(price.getText().trim()).setScale(2, RoundingMode.HALF_UP));
		} catch (NumberFormatException error) {
			JOptionPane.showMessageDialog(this, "价格格式不对", "提示", JOptionPane.WARNING_MESSAGE);
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<ProductDto>() {
			public ProductDto run() throws Exception {
				return support.saveProduct(session.token(), product);
			}
		}, new AsyncRunner.Success<ProductDto>() {
			public void run(ProductDto saved) {
				statusLabel.setText("已保存商品 " + saved.getName());
				loadProducts();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("保存失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void deleteProduct() {
		ProductDto product = selectedProduct();
		if (product == null) {
			JOptionPane.showMessageDialog(this, "先选中商品", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		if (JOptionPane.showConfirmDialog(this, "删除商品「" + product.getName() + "」？", "确认",
				JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<Boolean>() {
			public Boolean run() throws Exception {
				return support.deleteProduct(session.token(), product.getId());
			}
		}, new AsyncRunner.Success<Boolean>() {
			public void run(Boolean deleted) {
				statusLabel.setText(Boolean.TRUE.equals(deleted) ? "已删除" : "未删除");
				loadProducts();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("删除失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 订单 ---------------- */

	private JPanel buildOrderTab() {
		prepareTable(orderTable);
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		panel.add(new JScrollPane(orderTable), BorderLayout.CENTER);
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		actions.add(button("刷新", e -> loadOrders()));
		actions.add(button("发货", e -> shipSelected()));
		panel.add(actions, BorderLayout.SOUTH);
		return panel;
	}

	private void loadOrders() {
		AsyncRunner.run(new AsyncRunner.Task<List<OrderDTO>>() {
			public List<OrderDTO> run() throws Exception {
				return support.allOrders(session.token());
			}
		}, new AsyncRunner.Success<List<OrderDTO>>() {
			public void run(List<OrderDTO> rows) {
				orderModel.setRows(rows);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("订单加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void shipSelected() {
		int row = orderTable.getSelectedRow();
		if (row < 0) {
			JOptionPane.showMessageDialog(this, "先选中订单", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		OrderDTO order = orderModel.row(row);
		if (!"CREATED".equals(order.getStatus()) && !"PAID".equals(order.getStatus())) {
			JOptionPane.showMessageDialog(this, "只有已创建/已支付订单可以发货", "提示",
					JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		JTextField carrier = new JTextField("顺丰速运", 12);
		JTextField tracking = new JTextField("SF" + System.currentTimeMillis(), 18);
		JPanel form = new JPanel(new GridLayout(0, 1, 4, 4));
		form.add(new JLabel("承运商"));
		form.add(carrier);
		form.add(new JLabel("运单号"));
		form.add(tracking);
		if (JOptionPane.showConfirmDialog(this, form, "发货：订单 " + order.getId(),
				JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<OrderDetailDTO>() {
			public OrderDetailDTO run() throws Exception {
				return support.shipOrder(session.token(),
						new ShipOrderRequest(order.getId(), carrier.getText().trim(), tracking.getText().trim()));
			}
		}, new AsyncRunner.Success<OrderDetailDTO>() {
			public void run(OrderDetailDTO detail) {
				statusLabel.setText("已发货：订单 " + order.getId() + " / " + detail.getOrder().getStatus());
				loadOrders();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("发货失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 库存 ---------------- */

	private JPanel buildStockTab() {
		prepareTable(stockTable);
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		panel.add(new JScrollPane(stockTable), BorderLayout.CENTER);
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		actions.add(button("刷新", e -> loadStock()));
		actions.add(button("设置阈值", e -> setThresholdSelected()));
		panel.add(actions, BorderLayout.SOUTH);
		return panel;
	}

	private void loadStock() {
		AsyncRunner.run(new AsyncRunner.Task<List<StockAlertDTO>>() {
			public List<StockAlertDTO> run() throws Exception {
				return support.stockAlerts(session.token());
			}
		}, new AsyncRunner.Success<List<StockAlertDTO>>() {
			public void run(List<StockAlertDTO> rows) {
				stockModel.setRows(rows);
				if (stockModel.getRowCount() == 0) {
					statusLabel.setText("暂无低于阈值的商品，可选中商品后设置阈值");
				}
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("库存加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void setThresholdSelected() {
		int row = stockTable.getSelectedRow();
		if (row < 0) {
			JOptionPane.showMessageDialog(this, "先选中商品", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		StockAlertDTO alert = stockModel.row(row);
		String input = JOptionPane.showInputDialog(this, "设置「" + name(alert) + "」的库存阈值",
				String.valueOf(alert.getThreshold()));
		if (input == null || input.trim().isEmpty()) {
			return;
		}
		int threshold = parseInt(input, alert.getThreshold());
		AsyncRunner.run(new AsyncRunner.Task<StockAlertDTO>() {
			public StockAlertDTO run() throws Exception {
				return support.setThreshold(session.token(),
						new StockThresholdRequest(alert.getProduct().getId(), threshold));
			}
		}, new AsyncRunner.Success<StockAlertDTO>() {
			public void run(StockAlertDTO result) {
				statusLabel.setText("阈值已更新：" + name(result));
				loadStock();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("设置失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 统计 ---------------- */

	private JPanel buildStatisticsTab() {
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		fromField.setText(LocalDate.now().minusDays(30).toString());
		toField.setText(LocalDate.now().toString());
		actions.add(new JLabel("从"));
		actions.add(fromField);
		actions.add(new JLabel("到"));
		actions.add(toField);
		actions.add(button("生成统计", e -> runStatistics()));
		panel.add(actions, BorderLayout.NORTH);
		statsArea.setEditable(false);
		panel.add(new JScrollPane(statsArea), BorderLayout.CENTER);
		return panel;
	}

	private void runStatistics() {
		final StatisticsQuery query = new StatisticsQuery(fromField.getText().trim(), toField.getText().trim(), 5);
		AsyncRunner.run(new AsyncRunner.Task<StatisticsDTO>() {
			public StatisticsDTO run() throws Exception {
				return support.statistics(session.token(), query);
			}
		}, new AsyncRunner.Success<StatisticsDTO>() {
			public void run(StatisticsDTO stats) {
				if (stats == null) {
					statsArea.setText("（无数据）");
					return;
				}
				StringBuilder text = new StringBuilder();
				text.append("区间：").append(stats.getFromDate()).append(" ~ ").append(stats.getToDate()).append('\n');
				text.append("订单数：").append(stats.getOrderCount()).append('\n');
				text.append("订单金额：").append(money(stats.getOrderAmountCents())).append('\n');
				text.append("退款订单：").append(stats.getRefundedOrderCount()).append('\n');
				text.append("退款金额：").append(money(stats.getRefundAmountCents())).append('\n');
				text.append("净订单额：").append(money(stats.getNetOrderAmountCents())).append('\n');
				text.append("售出数量：").append(stats.getOrderedQuantity()).append(" / 净销量：")
						.append(stats.getNetQuantity()).append('\n');
				text.append("用户数：").append(stats.getUserCount()).append(" / 商品数：")
						.append(stats.getProductCount()).append(" / 低库存：").append(stats.getLowStockCount())
						.append('\n');
				text.append("状态分布：").append(stats.getStatusCounts()).append("\n\n");
				text.append("销量前五：\n");
				List<ProductSalesDTO> top = stats.getTopProducts();
				if (top != null) {
					for (ProductSalesDTO sales : top) {
						text.append("  ").append(sales.getProductName()).append("  售出 ")
								.append(sales.getOrderedQuantity()).append(" 件，金额 ")
								.append(money(sales.getOrderAmountCents())).append('\n');
					}
				}
				statsArea.setText(text.toString());
				statsArea.setCaretPosition(0);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statsArea.setText("统计失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 售后 ---------------- */

	private JPanel buildRefundTab() {
		prepareTable(refundTable);
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		panel.add(new JScrollPane(refundTable), BorderLayout.CENTER);
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		actions.add(button("刷新", e -> loadRefunds()));
		actions.add(button("通过", e -> reviewRefund(true)));
		actions.add(button("驳回", e -> reviewRefund(false)));
		panel.add(actions, BorderLayout.SOUTH);
		return panel;
	}

	private void loadRefunds() {
		AsyncRunner.run(new AsyncRunner.Task<List<RefundDTO>>() {
			public List<RefundDTO> run() throws Exception {
				return support.allRefunds(session.token());
			}
		}, new AsyncRunner.Success<List<RefundDTO>>() {
			public void run(List<RefundDTO> rows) {
				refundModel.setRows(rows);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("售后加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void reviewRefund(boolean approved) {
		int row = refundTable.getSelectedRow();
		if (row < 0) {
			JOptionPane.showMessageDialog(this, "先选中售后单", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		RefundDTO refund = refundModel.row(row);
		if (!"PENDING".equals(refund.getStatus())) {
			JOptionPane.showMessageDialog(this, "只有待审核的售后单可以处理", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		String note = JOptionPane.showInputDialog(this, approved ? "通过备注（可空）" : "驳回原因", "");
		if (note == null) {
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<RefundDTO>() {
			public RefundDTO run() throws Exception {
				return support.reviewRefund(session.token(),
						new RefundReviewRequest(refund.getId(), approved, note));
			}
		}, new AsyncRunner.Success<RefundDTO>() {
			public void run(RefundDTO result) {
				statusLabel.setText("售后 #" + result.getId() + " 已" + (approved ? "通过" : "驳回"));
				loadRefunds();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("审核失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 工单 ---------------- */

	private JPanel buildTicketTab() {
		prepareTable(ticketTable);
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		panel.add(new JScrollPane(ticketTable), BorderLayout.CENTER);
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		actions.add(button("刷新", e -> loadTickets()));
		actions.add(button("回复", e -> replyTicket()));
		panel.add(actions, BorderLayout.SOUTH);
		return panel;
	}

	private void loadTickets() {
		AsyncRunner.run(new AsyncRunner.Task<List<TicketDTO>>() {
			public List<TicketDTO> run() throws Exception {
				return support.allTickets(session.token());
			}
		}, new AsyncRunner.Success<List<TicketDTO>>() {
			public void run(List<TicketDTO> rows) {
				ticketModel.setRows(rows);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("工单加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void replyTicket() {
		int row = ticketTable.getSelectedRow();
		if (row < 0) {
			JOptionPane.showMessageDialog(this, "先选中工单", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		TicketDTO ticket = ticketModel.row(row);
		String last = "";
		if (ticket.getMessages() != null && !ticket.getMessages().isEmpty()) {
			List<TicketMessageDTO> messages = ticket.getMessages();
			last = messages.get(messages.size() - 1).getMessage();
		}
		JTextArea area = new JTextArea("【最近一条】" + last + "\n\n", 6, 40);
		area.setLineWrap(true);
		int choice = JOptionPane.showConfirmDialog(this, new JScrollPane(area), "回复工单 #" + ticket.getId(),
				JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		if (choice != JOptionPane.OK_OPTION) {
			return;
		}
		String message = area.getText().trim();
		if (message.isEmpty()) {
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<TicketDTO>() {
			public TicketDTO run() throws Exception {
				return support.replyTicket(session.token(), new TicketReplyRequest(ticket.getId(), message));
			}
		}, new AsyncRunner.Success<TicketDTO>() {
			public void run(TicketDTO result) {
				statusLabel.setText("已回复工单 #" + result.getId());
				loadTickets();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("回复失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 评价 ---------------- */

	private JPanel buildReviewTab() {
		JPanel panel = new JPanel(new BorderLayout(0, 6));
		panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
		top.add(new JLabel("商品 ID"));
		top.add(reviewProductField);
		JButton reload = button("刷新", e -> loadReviews());
		top.add(reload);
		JButton reply = button("回复选中", e -> replyReview());
		top.add(reply);
		panel.add(top, BorderLayout.NORTH);

		reviewTable.setRowHeight(24);
		reviewTable.setFillsViewportHeight(true);
		reviewTable.getTableHeader().setReorderingAllowed(false);
		panel.add(new JScrollPane(reviewTable), BorderLayout.CENTER);
		return panel;
	}

	/**
	 * 读取当前商品 ID 的评价（第一页，最多 50 条）。
	 */
	private void loadReviews() {
		final long productId;
		try {
			productId = Long.parseLong(reviewProductField.getText().trim());
		} catch (NumberFormatException error) {
			statusLabel.setText("商品 ID 必须是数字");
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<ReviewPageDTO>() {
			public ReviewPageDTO run() throws Exception {
				return reviews.list(new ReviewQuery(productId, 0, 1, 50));
			}
		}, new AsyncRunner.Success<ReviewPageDTO>() {
			public void run(ReviewPageDTO page) {
				reviewModel.setRows(page == null ? null : page.getRows());
				statusLabel.setText("商品 " + productId + " 共 " + (page == null ? 0 : page.getMatchedCount()) + " 条评价");
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("评价加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/**
	 * 回复选中的评价（协议 330）。
	 */
	private void replyReview() {
		int row = reviewTable.getSelectedRow();
		if (row < 0) {
			JOptionPane.showMessageDialog(this, "先选中评价", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		ProductReviewDTO review = reviewModel.row(row);
		String text = JOptionPane.showInputDialog(this, "回复「" + review.getContent() + "」", review.getAdminReply());
		if (text == null) {
			return;
		}
		final String reply = text.trim();
		if (reply.isEmpty()) {
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<String>() {
			public String run() throws Exception {
				reviews.reply(session.token(), new ReviewReplyRequest(review.getId(), reply));
				return "ok";
			}
		}, new AsyncRunner.Success<String>() {
			public void run(String ignored) {
				statusLabel.setText("已回复评价 #" + review.getId());
				loadReviews();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("回复失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/* ---------------- 工具 ---------------- */

	private static JButton button(String text, java.awt.event.ActionListener listener) {
		JButton button = new JButton(text);
		UiTheme.polish(button);
		button.addActionListener(listener);
		return button;
	}

	private static void prepareTable(JTable table) {
		table.setRowHeight(26);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);
	}

	private static int parseInt(String text, int fallback) {
		try {
			return Integer.parseInt(text.trim());
		} catch (NumberFormatException error) {
			return fallback;
		}
	}

	private static String money(long cents) {
		return "￥" + BigDecimal.valueOf(cents, 2).toPlainString();
	}

	private static String name(StockAlertDTO alert) {
		return alert == null || alert.getProduct() == null ? "-" : alert.getProduct().getName();
	}

	private static String statusText(String status) {
		if (status == null) {
			return "-";
		}
		switch (status) {
		case "PENDING":
			return "待审核";
		case "APPROVED":
			return "已通过";
		case "REJECTED":
			return "已驳回";
		case "OPEN":
			return "待处理";
		case "REPLIED":
			return "已回复";
		case "CLOSED":
			return "已关闭";
		default:
			return status;
		}
	}

	/* ---------------- 表格模型 ---------------- */

	private static final class ReviewTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;
		private final String[] columns = { "用户", "评分", "内容", "回复", "时间" };
		private List<ProductReviewDTO> rows = new ArrayList<ProductReviewDTO>();

		void setRows(List<ProductReviewDTO> newRows) {
			rows = newRows == null ? new ArrayList<ProductReviewDTO>() : newRows;
			fireTableDataChanged();
		}

		ProductReviewDTO row(int index) {
			return rows.get(index);
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			ProductReviewDTO row = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return row.getAuthorName();
			case 1:
				return row.getRating() + " 分";
			case 2:
				return row.getContent();
			case 3:
				return row.getAdminReply() == null ? "-" : row.getAdminReply();
			default:
				return row.getCreatedAt() == null ? "-" : row.getCreatedAt().replace('T', ' ');
			}
		}
	}

	private static final class ProductTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;
		private final String[] columns = { "ID", "名称", "CAS", "规格", "价格", "库存", "分类" };
		private List<ProductDto> rows = new ArrayList<ProductDto>();

		void setRows(List<ProductDto> newRows) {
			rows = newRows == null ? new ArrayList<ProductDto>() : newRows;
			fireTableDataChanged();
		}

		ProductDto row(int index) {
			return rows.get(index);
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			ProductDto row = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return row.getId();
			case 1:
				return row.getName();
			case 2:
				return row.getCas();
			case 3:
				return row.getSpec();
			case 4:
				return row.getPrice() == null ? "-" : "￥" + row.getPrice().toPlainString();
			case 5:
				return row.getStock();
			default:
				return row.getCategory();
			}
		}
	}

	private static final class OrderTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;
		private final String[] columns = { "ID", "用户", "金额", "状态", "下单时间" };
		private List<OrderDTO> rows = new ArrayList<OrderDTO>();

		void setRows(List<OrderDTO> newRows) {
			rows = newRows == null ? new ArrayList<OrderDTO>() : newRows;
			fireTableDataChanged();
		}

		OrderDTO row(int index) {
			return rows.get(index);
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			OrderDTO row = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return row.getId();
			case 1:
				return "用户 " + row.getUserId();
			case 2:
				return money(row.getTotalCents());
			case 3:
				return statusText(row.getStatus());
			default:
				return row.getCreatedAt() == null ? "-" : row.getCreatedAt().replace('T', ' ');
			}
		}
	}

	private static final class StockTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;
		private final String[] columns = { "商品", "库存", "阈值", "等级" };
		private List<StockAlertDTO> rows = new ArrayList<StockAlertDTO>();

		void setRows(List<StockAlertDTO> newRows) {
			rows = newRows == null ? new ArrayList<StockAlertDTO>() : newRows;
			fireTableDataChanged();
		}

		StockAlertDTO row(int index) {
			return rows.get(index);
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			StockAlertDTO row = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return name(row);
			case 1:
				return row.getProduct() == null ? "-" : row.getProduct().getStock();
			case 2:
				return row.getThreshold();
			default:
				return row.getLevel();
			}
		}
	}

	private static final class RefundTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;
		private final String[] columns = { "ID", "订单", "用户", "金额", "状态", "原因" };
		private List<RefundDTO> rows = new ArrayList<RefundDTO>();

		void setRows(List<RefundDTO> newRows) {
			rows = newRows == null ? new ArrayList<RefundDTO>() : newRows;
			fireTableDataChanged();
		}

		RefundDTO row(int index) {
			return rows.get(index);
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			RefundDTO row = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return row.getId();
			case 1:
				return row.getOrderId();
			case 2:
				return row.getUserId();
			case 3:
				return money(row.getAmountCents());
			case 4:
				return statusText(row.getStatus());
			default:
				return row.getReason();
			}
		}
	}

	private static final class TicketTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;
		private final String[] columns = { "ID", "标题", "状态", "创建时间" };
		private List<TicketDTO> rows = new ArrayList<TicketDTO>();

		void setRows(List<TicketDTO> newRows) {
			rows = newRows == null ? new ArrayList<TicketDTO>() : newRows;
			fireTableDataChanged();
		}

		TicketDTO row(int index) {
			return rows.get(index);
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			TicketDTO row = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return row.getId();
			case 1:
				return row.getTitle();
			case 2:
				return statusText(row.getStatus());
			default:
				return row.getCreatedAt() == null ? "-" : row.getCreatedAt().replace('T', ' ');
			}
		}
	}
}
