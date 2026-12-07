package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.AbstractTableModel;

import com.ascent.client.Session;
import com.ascent.client.SupportController;
import com.ascent.common.dto.OpenTicketRequest;
import com.ascent.common.dto.TicketDTO;
import com.ascent.common.dto.TicketMessageDTO;
import com.ascent.common.dto.TicketReplyRequest;

/** 客服工单：提交、查看、回复、关闭（230-233）。 */
@SuppressWarnings("serial")
public final class TicketDialog extends JDialog {

	private final Session session;
	private final SupportController support;
	private final TicketTableModel model = new TicketTableModel();
	private final JTable table;
	private final JTextArea conversation = new JTextArea();
	private final JLabel statusLabel = new JLabel(" ");

	/**
	 * 构造。
	 *
	 * @param owner   父窗口
	 * @param session 会话
	 * @param support 售后/工单控制器
	 */
	public TicketDialog(Frame owner, Session session, SupportController support) {
		super(owner, "我的工单", true);
		this.session = session;
		this.support = support;
		this.table = new JTable(model);
		buildGui();
		setSize(820, 560);
		setMinimumSize(new Dimension(680, 440));
		setLocationRelativeTo(owner);
		loadTickets();
	}

	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 8));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

		JLabel title = new JLabel("客服工单");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		root.add(title, BorderLayout.NORTH);

		table.setRowHeight(26);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);
		table.getColumnModel().getColumn(0).setPreferredWidth(40);
		table.getColumnModel().getColumn(1).setPreferredWidth(120);
		table.getColumnModel().getColumn(2).setPreferredWidth(60);
		table.getColumnModel().getColumn(3).setPreferredWidth(140);
		table.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				showSelected();
			}
		});
		JScrollPane tableScroll = new JScrollPane(table);
		tableScroll.setPreferredSize(new Dimension(360, 380));

		conversation.setEditable(false);
		conversation.setLineWrap(true);
		conversation.setWrapStyleWord(true);
		JScrollPane conversationScroll = new JScrollPane(conversation);
		conversationScroll.setPreferredSize(new Dimension(380, 380));
		JPanel conversationPanel = new JPanel(new BorderLayout(0, 4));
		conversationPanel.setBorder(BorderFactory.createTitledBorder("对话记录"));
		conversationPanel.add(conversationScroll, BorderLayout.CENTER);

		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tableScroll, conversationPanel);
		split.setResizeWeight(0.45);
		split.setBorder(null);
		root.add(split, BorderLayout.CENTER);

		JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		JButton create = new JButton("新建工单");
		JButton reply = new JButton("回复");
		JButton close = new JButton("关闭工单");
		JButton refresh = new JButton("刷新");
		JButton exit = new JButton("关闭窗口");
		UiTheme.polish(create);
		UiTheme.polish(reply);
		UiTheme.polish(close);
		UiTheme.polish(refresh);
		UiTheme.polish(exit);
		create.addActionListener(e -> createTicket());
		reply.addActionListener(e -> replySelected());
		close.addActionListener(e -> closeSelected());
		refresh.addActionListener(e -> loadTickets());
		exit.addActionListener(e -> setVisible(false));
		footer.add(statusLabel);
		footer.add(create);
		footer.add(reply);
		footer.add(close);
		footer.add(refresh);
		footer.add(exit);
		root.add(footer, BorderLayout.SOUTH);
		setContentPane(root);
	}

	private void loadTickets() {
		statusLabel.setText("正在加载...");
		AsyncRunner.run(new AsyncRunner.Task<List<TicketDTO>>() {
			public List<TicketDTO> run() throws Exception {
				return support.myTickets(session.token());
			}
		}, new AsyncRunner.Success<List<TicketDTO>>() {
			public void run(List<TicketDTO> rows) {
				model.setRows(rows);
				statusLabel.setText("共 " + model.getRowCount() + " 个工单");
				if (model.getRowCount() > 0) {
					table.setRowSelectionInterval(0, 0);
				} else {
					conversation.setText("");
				}
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private TicketDTO selected() {
		int row = table.getSelectedRow();
		return row < 0 ? null : model.row(row);
	}

	private void showSelected() {
		TicketDTO ticket = selected();
		if (ticket == null) {
			conversation.setText("");
			return;
		}
		StringBuilder text = new StringBuilder();
		text.append("工单 #").append(ticket.getId()).append("  ").append(ticket.getTitle()).append('\n');
		text.append("状态：").append(statusText(ticket.getStatus())).append('\n');
		text.append("----------------------------------------\n");
		List<TicketMessageDTO> messages = ticket.getMessages();
		if (messages != null) {
			for (TicketMessageDTO message : messages) {
				text.append(message.isAdmin() ? "[客服] " : "[我] ");
				text.append(message.getMessage()).append('\n');
				text.append("    ").append(message.getCreatedAt() == null ? ""
						: message.getCreatedAt().replace('T', ' ')).append("\n\n");
			}
		}
		conversation.setText(text.toString());
		conversation.setCaretPosition(0);
	}

	private void createTicket() {
		JTextField titleField = new JTextField(24);
		JTextField orderField = new JTextField("0", 8);
		JTextArea messageArea = new JTextArea(6, 32);
		messageArea.setLineWrap(true);
		messageArea.setWrapStyleWord(true);
		JPanel form = new JPanel(new GridLayout(0, 1, 4, 4));
		form.add(new JLabel("工单标题"));
		form.add(titleField);
		form.add(new JLabel("关联订单 ID（可填 0）"));
		form.add(orderField);
		form.add(new JLabel("问题描述"));
		form.add(new JScrollPane(messageArea));
		int choice = JOptionPane.showConfirmDialog(this, form, "新建工单", JOptionPane.OK_CANCEL_OPTION,
				JOptionPane.PLAIN_MESSAGE);
		if (choice != JOptionPane.OK_OPTION) {
			return;
		}
		String title = titleField.getText().trim();
		String message = messageArea.getText().trim();
		long orderId = 0L;
		try {
			orderId = Long.parseLong(orderField.getText().trim());
		} catch (NumberFormatException ignored) {
			// 非数字按 0 处理，服务端允许无关联订单
		}
		if (title.isEmpty() || message.isEmpty()) {
			JOptionPane.showMessageDialog(this, "标题和描述都要填", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		final long finalOrderId = orderId;
		statusLabel.setText("正在提交...");
		AsyncRunner.run(new AsyncRunner.Task<TicketDTO>() {
			public TicketDTO run() throws Exception {
				return support.openTicket(session.token(),
						new OpenTicketRequest(finalOrderId, title, message));
			}
		}, new AsyncRunner.Success<TicketDTO>() {
			public void run(TicketDTO ticket) {
				statusLabel.setText("已提交工单 #" + ticket.getId());
				loadTickets();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("提交失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void replySelected() {
		TicketDTO ticket = selected();
		if (ticket == null) {
			JOptionPane.showMessageDialog(this, "先选中一个工单", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		JTextArea replyArea = new JTextArea(6, 32);
		replyArea.setLineWrap(true);
		replyArea.setWrapStyleWord(true);
		int choice = JOptionPane.showConfirmDialog(this, new JScrollPane(replyArea), "回复工单 #" + ticket.getId(),
				JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		if (choice != JOptionPane.OK_OPTION) {
			return;
		}
		String message = replyArea.getText().trim();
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

	private void closeSelected() {
		TicketDTO ticket = selected();
		if (ticket == null) {
			JOptionPane.showMessageDialog(this, "先选中一个工单", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		if (JOptionPane.showConfirmDialog(this, "确定关闭工单 #" + ticket.getId() + "？", "确认",
				JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
			return;
		}
		AsyncRunner.run(new AsyncRunner.Task<TicketDTO>() {
			public TicketDTO run() throws Exception {
				return support.closeTicket(session.token(), ticket.getId());
			}
		}, new AsyncRunner.Success<TicketDTO>() {
			public void run(TicketDTO result) {
				statusLabel.setText("工单 #" + result.getId() + " 已关闭");
				loadTickets();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("操作失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/** 工单状态文案。 */
	private static String statusText(String status) {
		if (status == null) {
			return "-";
		}
		switch (status) {
		case "OPEN":
			return "处理中";
		case "REPLIED":
			return "已回复";
		case "CLOSED":
			return "已关闭";
		default:
			return status;
		}
	}

	/** 工单表格模型。 */
	private static class TicketTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		private final String[] columns = { "编号", "标题", "状态", "创建时间" };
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
