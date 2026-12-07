package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;

import com.ascent.client.OrderController;
import com.ascent.client.ReviewController;
import com.ascent.client.Session;
import com.ascent.client.SupportController;
import com.ascent.common.dto.OrderDetailDTO;
import com.ascent.shared.dto.OrderDto;

/**
 * 我的订单：列表 + 详情 + 确认收货（协议 202/203）。
 *
 * <p>
 * 订单状态由服务端维护：已创建 → 已发货 → 已完成。用户只能对“已发货”的订单
 * 确认收货；确认成功后状态变为“已完成”，并写入一条状态历史。
 * </p>
 *
 * @author ascent
 * @version 2.1
 */
@SuppressWarnings("serial")
public class OrderHistoryDialog extends JDialog {

	/** 会话。 */
	private final Session session;

	/** 订单控制器。 */
	private final OrderController orderController;

	/** 评价控制器（可空）。 */
	private final ReviewController reviews;

	/** 售后控制器（可空）。 */
	private final SupportController support;

	/** 表格。 */
	private JTable table;

	/** 模型。 */
	private OrderTableModel model;

	/** 状态提示。 */
	private JLabel statusLabel;

	/** 详情按钮。 */
	private JButton detailButton;

	/** 确认收货按钮。 */
	private JButton receiveButton;

	/** 刷新按钮。 */
	private JButton refreshButton;

	/** 是否请求中。 */
	private boolean busy;

	/**
	 * 构造。
	 *
	 * @param parent          父窗口
	 * @param session         会话
	 * @param orderController 订单控制器
	 * @param reviews         评价控制器（可空）
	 * @param support         售后控制器（可空）
	 */
	public OrderHistoryDialog(Frame parent, Session session, OrderController orderController,
			ReviewController reviews, SupportController support) {
		super(parent, "我的订单", true);
		this.session = session;
		this.orderController = orderController;
		this.reviews = reviews;
		this.support = support;

		buildGui();
		setSize(760, 460);
		setMinimumSize(new Dimension(640, 360));
		setLocationRelativeTo(parent);
		loadOrders();
	}

	/**
	 * 构建界面。
	 */
	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 8));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

		JLabel title = new JLabel("我的订单（状态由服务端维护）");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		root.add(title, BorderLayout.NORTH);

		model = new OrderTableModel();
		table = new JTable(model);
		table.setRowHeight(26);
		table.setFillsViewportHeight(true);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.getTableHeader().setReorderingAllowed(false);
		table.getSelectionModel().addListSelectionListener(
				new javax.swing.event.ListSelectionListener() {
					public void valueChanged(javax.swing.event.ListSelectionEvent event) {
						if (!event.getValueIsAdjusting()) {
							updateButtons();
						}
					}
				});

		JPanel center = new JPanel(new BorderLayout(0, 6));
		center.add(new JScrollPane(table), BorderLayout.CENTER);
		statusLabel = new JLabel(" ");
		statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 12f));
		statusLabel.setForeground(new Color(0x66, 0x66, 0x66));
		center.add(statusLabel, BorderLayout.SOUTH);
		root.add(center, BorderLayout.CENTER);

		root.add(buildFooter(), BorderLayout.SOUTH);
		setContentPane(root);
	}

	/**
	 * 底部按钮。
	 *
	 * @return 按钮面板
	 */
	private JPanel buildFooter() {
		JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		refreshButton = new JButton("刷新");
		detailButton = new JButton("查看详情");
		receiveButton = new JButton("确认收货");
		JButton closeButton = new JButton("关闭");
		for (JButton button : new JButton[] { refreshButton, detailButton, receiveButton, closeButton }) {
			UiTheme.polish(button);
			footer.add(button);
		}

		refreshButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				loadOrders();
			}
		});
		detailButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				showDetail();
			}
		});
		receiveButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				confirmReceipt();
			}
		});
		closeButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				setVisible(false);
			}
		});
		updateButtons();
		return footer;
	}

	/**
	 * 加载订单列表。
	 */
	private void loadOrders() {
		setBusy(true, "正在加载订单...");
		AsyncRunner.run(new AsyncRunner.Task<List<OrderDto>>() {
			public List<OrderDto> run() throws Exception {
				return orderController.listMyOrders(session.token());
			}
		}, new AsyncRunner.Success<List<OrderDto>>() {
			public void run(List<OrderDto> orders) {
				setBusy(false, null);
				model.setOrders(orders);
				statusLabel.setText("共 " + model.getRowCount() + " 个订单");
				updateButtons();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				statusLabel.setText("加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/**
	 * 当前选中订单。
	 *
	 * @return 订单，未选中返回 null
	 */
	private OrderDto selectedOrder() {
		int viewRow = table.getSelectedRow();
		if (viewRow < 0) {
			return null;
		}
		return model.orderAt(table.convertRowIndexToModel(viewRow));
	}

	/**
	 * 查看详情（203）。
	 */
	private void showDetail() {
		final OrderDto order = selectedOrder();
		if (order == null || busy) {
			return;
		}
		setBusy(true, "正在读取订单详情...");
		AsyncRunner.run(new AsyncRunner.Task<OrderDetailDTO>() {
			public OrderDetailDTO run() throws Exception {
				return orderController.getOrderDetail(session.token(), order.getId());
			}
		}, new AsyncRunner.Success<OrderDetailDTO>() {
			public void run(OrderDetailDTO detail) {
				setBusy(false, null);
				OrderDetailDialog dialog = new OrderDetailDialog(OrderHistoryDialog.this, session, detail,
						reviews, support);
				dialog.setVisible(true);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				JOptionPane.showMessageDialog(OrderHistoryDialog.this,
						Errors.friendly(error), "查看详情失败", JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	/**
	 * 确认收货（202）。
	 */
	private void confirmReceipt() {
		final OrderDto order = selectedOrder();
		if (order == null || busy) {
			return;
		}
		if (!"SHIPPED".equals(order.getStatus())) {
			JOptionPane.showMessageDialog(this, "只有“已发货”的订单可以确认收货。",
					"提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		int answer = JOptionPane.showConfirmDialog(this,
				"确认已收到订单 " + order.getOrderNo() + " 的商品吗？", "确认收货",
				JOptionPane.YES_NO_OPTION);
		if (answer != JOptionPane.YES_OPTION) {
			return;
		}
		setBusy(true, "正在确认收货...");
		AsyncRunner.run(new AsyncRunner.Task<OrderDetailDTO>() {
			public OrderDetailDTO run() throws Exception {
				return orderController.confirmReceipt(session.token(), order.getId());
			}
		}, new AsyncRunner.Success<OrderDetailDTO>() {
			public void run(OrderDetailDTO detail) {
				setBusy(false, null);
				String status = detail.getOrder() == null ? "COMPLETED" : detail.getOrder().getStatus();
				JOptionPane.showMessageDialog(OrderHistoryDialog.this,
						"确认收货成功，订单状态：" + statusText(status),
						"提示", JOptionPane.INFORMATION_MESSAGE);
				loadOrders();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				JOptionPane.showMessageDialog(OrderHistoryDialog.this,
						Errors.friendly(error), "确认收货失败", JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	/**
	 * 更新按钮可用性。
	 */
	private void updateButtons() {
		boolean hasSelection = table != null && table.getSelectedRow() >= 0;
		boolean shipped = hasSelection && "SHIPPED".equals(selectedOrder().getStatus());
		if (detailButton != null) {
			detailButton.setEnabled(!busy && hasSelection);
			receiveButton.setEnabled(!busy && shipped);
			refreshButton.setEnabled(!busy);
		}
	}

	/**
	 * 切换忙碌状态。
	 *
	 * @param running 是否请求中
	 * @param message 状态提示
	 */
	private void setBusy(boolean running, String message) {
		busy = running;
		if (message != null && statusLabel != null) {
			statusLabel.setText(message);
		}
		updateButtons();
	}

	/**
	 * 状态英文名转中文。
	 *
	 * @param status 服务端状态名
	 * @return 中文描述
	 */
	static String statusText(String status) {
		if (status == null) {
			return "-";
		}
		switch (status) {
		case "CREATED":
			return "已创建";
		case "PAID":
			return "已支付";
		case "SHIPPED":
			return "已发货";
		case "COMPLETED":
			return "已完成";
		case "CANCELLED":
			return "已取消";
		case "REFUNDING":
			return "售后中";
		case "REFUNDED":
			return "已退款";
		default:
			return status;
		}
	}

	/**
	 * 订单表格模型。
	 */
	private static class OrderTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		private final String[] columns = { "订单号", "下单时间", "金额", "状态" };

		private List<OrderDto> orders = new ArrayList<OrderDto>();

		/**
		 * 替换数据。
		 *
		 * @param newOrders 订单
		 */
		void setOrders(List<OrderDto> newOrders) {
			orders = newOrders == null ? new ArrayList<OrderDto>() : new ArrayList<OrderDto>(newOrders);
			fireTableDataChanged();
		}

		/**
		 * 取指定行订单。
		 *
		 * @param row 行号
		 * @return 订单
		 */
		OrderDto orderAt(int row) {
			return orders.get(row);
		}

		public int getRowCount() {
			return orders.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			OrderDto order = orders.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return order.getOrderNo();
			case 1:
				return order.getCreatedAt() == null ? "-"
						: order.getCreatedAt().replace('T', ' ');
			case 2:
				BigDecimal amount = order.getTotalAmount();
				return amount == null ? "-" : "￥" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
			default:
				return statusText(order.getStatus());
			}
		}
	}
}
