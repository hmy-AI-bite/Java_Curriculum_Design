package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.AbstractTableModel;

import com.ascent.common.dto.FulfillmentDTO;
import com.ascent.common.dto.OrderDTO;
import com.ascent.common.dto.OrderDetailDTO;
import com.ascent.common.dto.OrderEventDTO;
import com.ascent.common.dto.OrderItemDTO;

/**
 * 订单详情（协议 203）：订单头、明细、物流、状态历史。
 *
 * @author ascent
 * @version 2.1
 */
@SuppressWarnings("serial")
public class OrderDetailDialog extends JDialog {

	/** 订单详情。 */
	private final OrderDetailDTO detail;

	/**
	 * 构造。
	 *
	 * @param parent 父窗口
	 * @param detail 订单详情
	 */
	public OrderDetailDialog(java.awt.Window parent, OrderDetailDTO detail) {
		super(parent, "订单详情", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
		this.detail = detail;

		buildGui();
		setSize(620, 560);
		setMinimumSize(new Dimension(560, 460));
		setLocationRelativeTo(parent);
	}

	/**
	 * 构建界面。
	 */
	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 10));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

		root.add(buildHeader(), BorderLayout.NORTH);

		JPanel center = new JPanel();
		center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
		center.add(buildItemsSection());
		center.add(Box.createVerticalStrut(8));
		center.add(buildFulfillmentSection());
		center.add(Box.createVerticalStrut(8));
		center.add(buildEventsSection());
		root.add(center, BorderLayout.CENTER);

		root.add(buildFooter(), BorderLayout.SOUTH);
		setContentPane(root);
	}

	/**
	 * 订单头。
	 *
	 * @return 面板
	 */
	private JPanel buildHeader() {
		OrderDTO order = detail.getOrder();
		JPanel panel = new JPanel(new java.awt.GridBagLayout());
		panel.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(0xD0, 0xD0, 0xD0)),
				BorderFactory.createEmptyBorder(10, 12, 10, 12)));

		String orderNo = order == null ? "-" : composeOrderNo(order);
		String createdAt = order == null || order.getCreatedAt() == null ? "-"
				: order.getCreatedAt().replace('T', ' ');
		String status = order == null ? "-" : OrderHistoryDialog.statusText(order.getStatus());
		String amount = order == null ? "-" : money(order.getTotalCents());

		JLabel title = new JLabel("订单号 " + orderNo);
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));

		java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
		c.insets = new java.awt.Insets(0, 0, 4, 12);
		c.anchor = java.awt.GridBagConstraints.WEST;
		panel.add(title, c);

		c.gridx = 1;
		panel.add(new JLabel("状态：" + status), c);

		c.gridx = 0;
		c.gridy = 1;
		panel.add(new JLabel("下单时间：" + createdAt), c);

		c.gridx = 1;
		panel.add(new JLabel("金额：" + amount), c);

		return panel;
	}

	/**
	 * 明细区。
	 *
	 * @return 面板
	 */
	private JPanel buildItemsSection() {
		JPanel panel = new JPanel(new BorderLayout(0, 4));
		JLabel title = new JLabel("商品明细");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
		panel.add(title, BorderLayout.NORTH);

		ItemTableModel model = new ItemTableModel();
		OrderDTO order = detail.getOrder();
		if (order != null && order.getItems() != null) {
			model.setItems(order.getItems());
		}
		JTable table = new JTable(model);
		table.setRowHeight(24);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);
		JScrollPane scroll = new JScrollPane(table);
		scroll.setPreferredSize(new Dimension(560, 130));
		panel.add(scroll, BorderLayout.CENTER);
		return panel;
	}

	/**
	 * 物流区。
	 *
	 * @return 面板
	 */
	private JPanel buildFulfillmentSection() {
		JPanel panel = new JPanel(new BorderLayout(0, 4));
		JLabel title = new JLabel("物流信息");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
		panel.add(title, BorderLayout.NORTH);

		FulfillmentDTO fulfillment = detail.getFulfillment();
		JLabel body = new JLabel();
		if (fulfillment == null) {
			body.setText("尚未发货");
			body.setForeground(new Color(0x88, 0x88, 0x88));
		} else {
			body.setText("<html>承运方：" + text(fulfillment.getCarrier())
					+ "<br>运单号：" + text(fulfillment.getTrackingNumber())
					+ "<br>发货时间：" + timeText(fulfillment.getShippedAt())
					+ "<br>收货时间：" + timeText(fulfillment.getReceivedAt()) + "</html>");
		}
		panel.add(body, BorderLayout.CENTER);
		return panel;
	}

	/**
	 * 状态历史区。
	 *
	 * @return 面板
	 */
	private JPanel buildEventsSection() {
		JPanel panel = new JPanel(new BorderLayout(0, 4));
		JLabel title = new JLabel("状态历史");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
		panel.add(title, BorderLayout.NORTH);

		StringBuilder builder = new StringBuilder();
		List<OrderEventDTO> events = detail.getEvents();
		if (events == null || events.isEmpty()) {
			builder.append("暂无记录");
		} else {
			for (OrderEventDTO event : events) {
				builder.append(timeText(event.getCreatedAt())).append("  ")
						.append(OrderHistoryDialog.statusText(event.getFromStatus())).append(" → ")
						.append(OrderHistoryDialog.statusText(event.getToStatus()));
				if (event.getNote() != null && !event.getNote().isEmpty()) {
					builder.append("（").append(event.getNote()).append("）");
				}
				builder.append('\n');
			}
		}
		JTextArea area = new JTextArea(builder.toString());
		area.setEditable(false);
		area.setFont(area.getFont().deriveFont(Font.PLAIN, 12f));
		area.setBackground(panel.getBackground());
		area.setLineWrap(true);
		JScrollPane scroll = new JScrollPane(area);
		scroll.setPreferredSize(new Dimension(560, 90));
		panel.add(scroll, BorderLayout.CENTER);
		return panel;
	}

	/**
	 * 底部按钮。
	 *
	 * @return 面板
	 */
	private JPanel buildFooter() {
		JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		JButton closeButton = new JButton("关闭");
		UiTheme.polish(closeButton);
		footer.add(closeButton);
		closeButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				setVisible(false);
			}
		});
		return footer;
	}

	/**
	 * 拼订单号：下单时间去符号 + "-" + 主键。
	 *
	 * @param order 订单
	 * @return 订单号
	 */
	private static String composeOrderNo(OrderDTO order) {
		String createdAt = order.getCreatedAt() == null ? "" : order.getCreatedAt();
		return createdAt.replace("-", "").replace(":", "").replace("T", "").replace(" ", "") + "-"
				+ order.getId();
	}

	/**
	 * 分转元字符串。
	 *
	 * @param cents 金额（分）
	 * @return 形如 ￥12.00
	 */
	private static String money(long cents) {
		return "￥" + BigDecimal.valueOf(cents, 2).setScale(2, RoundingMode.HALF_UP).toPlainString();
	}

	/**
	 * 空值兜底。
	 *
	 * @param value 原值
	 * @return 文本
	 */
	private static String text(String value) {
		return value == null || value.isEmpty() ? "-" : value;
	}

	/**
	 * 时间兜底。
	 *
	 * @param value ISO 时间
	 * @return 文本
	 */
	private static String timeText(String value) {
		return value == null || value.isEmpty() ? "-" : value.replace('T', ' ');
	}

	/**
	 * 明细表格模型。
	 */
	private static class ItemTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		private final String[] columns = { "商品名称", "单价", "数量", "小计" };

		private List<OrderItemDTO> items = new java.util.ArrayList<OrderItemDTO>();

		/**
		 * 替换数据。
		 *
		 * @param newItems 明细
		 */
		void setItems(List<OrderItemDTO> newItems) {
			items = newItems == null ? new java.util.ArrayList<OrderItemDTO>() : newItems;
			fireTableDataChanged();
		}

		public int getRowCount() {
			return items.size();
		}

		public int getColumnCount() {
			return columns.length;
		}

		public String getColumnName(int column) {
			return columns[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			OrderItemDTO item = items.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return item.getProductName();
			case 1:
				return money(item.getUnitPriceCents());
			case 2:
				return String.valueOf(item.getQuantity());
			default:
				return money(item.getUnitPriceCents() * item.getQuantity());
			}
		}
	}
}
