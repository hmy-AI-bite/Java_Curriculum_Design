package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.math.BigDecimal;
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
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.AbstractTableModel;

import com.ascent.client.Session;
import com.ascent.client.SupportController;
import com.ascent.common.dto.RefundDTO;
import com.ascent.common.dto.RefundRequest;

/** 售后：申请退款与我的售后记录（220 / 221）。 */
@SuppressWarnings("serial")
public final class RefundDialog extends JDialog {

	private final Session session;
	private final SupportController support;
	private final JTextField orderField = new JTextField(10);
	private final JTextArea reasonArea = new JTextArea(3, 36);
	private RefundTableModel model;
	private JLabel statusLabel;
	private JButton applyButton;

	/**
	 * 构造。
	 *
	 * @param owner        父窗口
	 * @param session      会话
	 * @param support      售后控制器
	 * @param presetOrderId 预设订单主键，0 表示手填
	 */
	public RefundDialog(java.awt.Window owner, Session session, SupportController support, long presetOrderId) {
		super(owner, "售后", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
		this.session = session;
		this.support = support;
		if (presetOrderId > 0) {
			orderField.setText(String.valueOf(presetOrderId));
			orderField.setEditable(false);
		}
		buildGui();
		setSize(620, 520);
		setMinimumSize(new Dimension(540, 420));
		setLocationRelativeTo(owner);
		loadRefunds();
	}

	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 8));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

		JLabel title = new JLabel("售后：退款申请与记录");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		root.add(title, BorderLayout.NORTH);

		JPanel center = new JPanel(new BorderLayout(0, 8));
		center.add(buildForm(), BorderLayout.NORTH);
		center.add(buildTable(), BorderLayout.CENTER);
		root.add(center, BorderLayout.CENTER);

		JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		statusLabel = new JLabel(" ");
		JButton refresh = new JButton("刷新");
		JButton close = new JButton("关闭");
		UiTheme.polish(refresh);
		UiTheme.polish(close);
		refresh.addActionListener(e -> loadRefunds());
		close.addActionListener(e -> setVisible(false));
		footer.add(statusLabel);
		footer.add(refresh);
		footer.add(close);
		root.add(footer, BorderLayout.SOUTH);
		setContentPane(root);
	}

	private JPanel buildForm() {
		JPanel form = new JPanel(new BorderLayout(0, 6));
		form.setBorder(BorderFactory.createTitledBorder("申请退款"));

		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
		top.add(new JLabel("订单 ID"));
		top.add(orderField);
		form.add(top, BorderLayout.NORTH);

		reasonArea.setLineWrap(true);
		reasonArea.setWrapStyleWord(true);
		form.add(new JScrollPane(reasonArea), BorderLayout.CENTER);

		JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		applyButton = new JButton("提交申请");
		UiTheme.polish(applyButton);
		applyButton.addActionListener(e -> apply());
		actions.add(applyButton);
		form.add(actions, BorderLayout.SOUTH);
		return form;
	}

	private JPanel buildTable() {
		model = new RefundTableModel();
		JTable table = new JTable(model);
		table.setRowHeight(26);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);
		JScrollPane scroll = new JScrollPane(table);
		scroll.setPreferredSize(new Dimension(580, 180));
		JPanel panel = new JPanel(new BorderLayout(0, 4));
		panel.setBorder(BorderFactory.createTitledBorder("我的售后记录"));
		panel.add(scroll, BorderLayout.CENTER);
		return panel;
	}

	private void loadRefunds() {
		statusLabel.setText("正在加载...");
		AsyncRunner.run(new AsyncRunner.Task<List<RefundDTO>>() {
			public List<RefundDTO> run() throws Exception {
				return support.myRefunds(session.token());
			}
		}, new AsyncRunner.Success<List<RefundDTO>>() {
			public void run(List<RefundDTO> rows) {
				model.setRows(rows);
				statusLabel.setText("共 " + model.getRowCount() + " 条");
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void apply() {
		String reason = reasonArea.getText().trim();
		long orderId;
		try {
			orderId = Long.parseLong(orderField.getText().trim());
		} catch (NumberFormatException error) {
			JOptionPane.showMessageDialog(this, "请填写有效的订单 ID", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		if (reason.isEmpty()) {
			JOptionPane.showMessageDialog(this, "请填写退款原因", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		applyButton.setEnabled(false);
		statusLabel.setText("正在提交...");
		AsyncRunner.run(new AsyncRunner.Task<RefundDTO>() {
			public RefundDTO run() throws Exception {
				return support.applyRefund(session.token(), new RefundRequest(orderId, reason));
			}
		}, new AsyncRunner.Success<RefundDTO>() {
			public void run(RefundDTO refund) {
				applyButton.setEnabled(true);
				reasonArea.setText("");
				JOptionPane.showMessageDialog(RefundDialog.this,
						"已提交，状态：" + statusText(refund.getStatus()), "提示",
						JOptionPane.INFORMATION_MESSAGE);
				loadRefunds();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				applyButton.setEnabled(true);
				JOptionPane.showMessageDialog(RefundDialog.this, Errors.friendly(error), "提交失败",
						JOptionPane.WARNING_MESSAGE);
				statusLabel.setText("提交失败");
			}
		}, null);
	}

	static String statusText(String status) {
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
		default:
			return status;
		}
	}

	/** 售后表格模型。 */
	private static class RefundTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		private final String[] columns = { "编号", "订单", "金额", "状态", "原因", "申请时间" };
		private List<RefundDTO> rows = new ArrayList<RefundDTO>();

		void setRows(List<RefundDTO> newRows) {
			rows = newRows == null ? new ArrayList<RefundDTO>() : newRows;
			fireTableDataChanged();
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
				return "￥" + BigDecimal.valueOf(row.getAmountCents(), 2).toPlainString();
			case 3:
				return statusText(row.getStatus());
			case 4:
				return row.getReason();
			default:
				return row.getCreatedAt() == null ? "-" : row.getCreatedAt().replace('T', ' ');
			}
		}
	}
}
