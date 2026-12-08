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
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableColumn;

import com.ascent.client.CartController;
import com.ascent.client.Session;
import com.ascent.common.dto.CartLineDTO;
import com.ascent.common.dto.ProductDTO;
import com.ascent.shared.dto.OrderDto;

/**
 * 购物车对话框（服务端购物车，协议 210-213）。
 *
 * <p>
 * 打开时从服务端拉取购物车；改数量逐行写回（数量是绝对值，重复提交不会翻倍）；
 * 结算调用 {@code CHECKOUT_CART}，由服务端扣库存、建订单并清空购物车。
 * 失败（例如库存不足）保留当前内容，让用户改数量后重试。
 * </p>
 *
 * @author ascent
 * @version 2.1
 */
@SuppressWarnings("serial")
public class ShoppingCartDialog extends JDialog {

	/** 空购物车提示。 */
	private static final String EMPTY_TIP = "购物车是空的，去商品列表里挑几件吧。";

	/** 会话。 */
	private final Session session;

	/** 购物车控制器。 */
	private final CartController cartController;

	/** 父窗口。 */
	private final Frame parentFrame;

	/** 表格。 */
	private JTable table;

	/** 模型。 */
	private CartTableModel model;

	/** 总价。 */
	private JLabel totalLabel;

	/** 空提示。 */
	private JLabel emptyTip;

	/** 内容区。 */
	private JPanel contentPanel;

	/** 清空按钮。 */
	private JButton clearButton;

	/** 提交按钮。 */
	private JButton submitButton;

	/** 关闭按钮。 */
	private JButton closeButton;

	/** 当前购物车数据。 */
	private List<CartLineDTO> lines = new ArrayList<CartLineDTO>();

	/** 是否请求中。 */
	private boolean busy;

	/**
	 * 构造。
	 *
	 * @param parent         父窗口
	 * @param session        会话
	 * @param cartController 购物车控制器
	 */
	public ShoppingCartDialog(Frame parent, Session session, CartController cartController) {
		super(parent, "购物车", true);
		this.parentFrame = parent;
		this.session = session;
		this.cartController = cartController;

		buildGui();
		setSize(700, 470);
		setMinimumSize(new Dimension(620, 380));
		setLocationRelativeTo(parent);
		loadCart();
	}

	/**
	 * 构建界面。
	 */
	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 10));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

		JLabel title = new JLabel("已选商品（保存在服务器，换机器也不会丢）");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		root.add(title, BorderLayout.NORTH);

		contentPanel = new JPanel(new BorderLayout());
		model = new CartTableModel();
		table = new JTable(model);
		table.setRowHeight(28);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);
		installQuantityEditor();

		emptyTip = new JLabel(EMPTY_TIP);
		emptyTip.setForeground(new Color(0x99, 0x99, 0x99));
		emptyTip.setHorizontalAlignment(JLabel.CENTER);

		root.add(contentPanel, BorderLayout.CENTER);
		root.add(buildFooter(), BorderLayout.SOUTH);
		setContentPane(root);
		render();
	}

	/**
	 * 数量列用微调框编辑，0 表示移除该商品。
	 */
	private void installQuantityEditor() {
		TableColumn column = table.getColumnModel().getColumn(CartTableModel.COL_QUANTITY);
		column.setCellEditor(new SpinnerEditor(new SpinnerNumberModel(1, 0, 9999, 1)));
		column.setPreferredWidth(80);
		column.setMaxWidth(100);
	}

	/**
	 * 底部。
	 *
	 * @return 底部面板
	 */
	private JPanel buildFooter() {
		JPanel footer = new JPanel(new BorderLayout());
		totalLabel = new JLabel();
		totalLabel.setFont(totalLabel.getFont().deriveFont(Font.BOLD, 15f));
		totalLabel.setForeground(new Color(0xC0, 0x39, 0x2B));
		footer.add(totalLabel, BorderLayout.WEST);

		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		clearButton = new JButton("清空购物车");
		closeButton = new JButton("关闭");
		submitButton = new JButton("提交订单");
		for (JButton button : new JButton[] { clearButton, closeButton, submitButton }) {
			UiTheme.polish(button);
			buttons.add(button);
		}
		submitButton.setPreferredSize(new Dimension(100, 30));
		footer.add(buttons, BorderLayout.EAST);

		clearButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				clearCart();
			}
		});
		closeButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				setVisible(false);
			}
		});
		submitButton.addActionListener(new java.awt.event.ActionListener() {
			public void actionPerformed(java.awt.event.ActionEvent event) {
				submitOrder();
			}
		});
		return footer;
	}

	/**
	 * 从服务端加载购物车。
	 */
	private void loadCart() {
		setBusy(true, "正在加载购物车...");
		AsyncRunner.run(new AsyncRunner.Task<List<CartLineDTO>>() {
			public List<CartLineDTO> run() throws Exception {
				return cartController.list(session.token());
			}
		}, new AsyncRunner.Success<List<CartLineDTO>>() {
			public void run(List<CartLineDTO> result) {
				setBusy(false, null);
				applyLines(result);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				totalLabel.setText("加载失败：" + Errors.friendly(error));
				render();
			}
		}, null);
	}

	/**
	 * 用最新数据替换本地缓存并重绘。
	 *
	 * @param result 服务端返回的购物车
	 */
	private void applyLines(List<CartLineDTO> result) {
		lines = result == null ? new ArrayList<CartLineDTO>() : new ArrayList<CartLineDTO>(result);
		model.setLines(lines);
		render();
	}

	/**
	 * 重绘空状态、总价与按钮。
	 */
	private void render() {
		contentPanel.removeAll();
		if (lines.isEmpty()) {
			contentPanel.add(emptyTip, BorderLayout.CENTER);
		} else {
			contentPanel.add(new JScrollPane(table), BorderLayout.CENTER);
		}
		BigDecimal total = total();
		int count = count();
		totalLabel.setText("共 " + count + " 件，合计：￥" + total.toPlainString());
		submitButton.setEnabled(!busy && !lines.isEmpty());
		clearButton.setEnabled(!busy && !lines.isEmpty());
		contentPanel.revalidate();
		contentPanel.repaint();
	}

	/**
	 * 总金额。
	 *
	 * @return 金额，保留两位小数
	 */
	private BigDecimal total() {
		BigDecimal total = BigDecimal.ZERO;
		for (CartLineDTO line : lines) {
			ProductDTO product = line.getProduct();
			if (product != null) {
				total = total.add(BigDecimal.valueOf(product.getPriceCents(), 2)
						.multiply(BigDecimal.valueOf(line.getQuantity())));
			}
		}
		return total.setScale(2, RoundingMode.HALF_UP);
	}

	/**
	 * 总件数。
	 *
	 * @return 件数
	 */
	private int count() {
		int count = 0;
		for (CartLineDTO line : lines) {
			count += line.getQuantity();
		}
		return count;
	}

	/**
	 * 修改某行数量，写回服务端。
	 *
	 * @param rowIndex 行号
	 * @param quantity 目标数量，0 表示移除
	 */
	private void changeQuantity(int rowIndex, int quantity) {
		if (busy || rowIndex < 0 || rowIndex >= lines.size()) {
			return;
		}
		final CartLineDTO line = lines.get(rowIndex);
		final int target = Math.max(0, quantity);
		setBusy(true, "正在保存数量...");
		AsyncRunner.run(new AsyncRunner.Task<List<CartLineDTO>>() {
			public List<CartLineDTO> run() throws Exception {
				return cartController.set(session.token(), line.getProductId(), target);
			}
		}, new AsyncRunner.Success<List<CartLineDTO>>() {
			public void run(List<CartLineDTO> result) {
				setBusy(false, null);
				applyLines(result);
				notifyParent();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				model.fireTableDataChanged();
				JOptionPane.showMessageDialog(ShoppingCartDialog.this,
						Errors.friendly(error), "修改数量失败", JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	/**
	 * 清空购物车。
	 */
	private void clearCart() {
		if (busy || lines.isEmpty()) {
			return;
		}
		int answer = JOptionPane.showConfirmDialog(this, "确定清空购物车里的所有商品吗？",
				"清空购物车", JOptionPane.YES_NO_OPTION);
		if (answer != JOptionPane.YES_OPTION) {
			return;
		}
		setBusy(true, "正在清空...");
		AsyncRunner.run(new AsyncRunner.Task<Boolean>() {
			public Boolean run() throws Exception {
				return Boolean.valueOf(cartController.clear(session.token()));
			}
		}, new AsyncRunner.Success<Boolean>() {
			public void run(Boolean cleared) {
				setBusy(false, null);
				applyLines(new ArrayList<CartLineDTO>());
				notifyParent();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				JOptionPane.showMessageDialog(ShoppingCartDialog.this,
						Errors.friendly(error), "清空失败", JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	/**
	 * 提交订单。
	 */
	private void submitOrder() {
		if (busy || lines.isEmpty()) {
			return;
		}
		setBusy(true, "正在提交订单...");
		AsyncRunner.run(new AsyncRunner.Task<OrderDto>() {
			public OrderDto run() throws Exception {
				return cartController.checkout(session.token());
			}
		}, new AsyncRunner.Success<OrderDto>() {
			public void run(OrderDto order) {
				setBusy(false, null);
				applyLines(new ArrayList<CartLineDTO>());
				notifyParent();
				ShoppingMessageDialog dialog = new ShoppingMessageDialog(parentFrame, order);
				dialog.setVisible(true);
				setVisible(false);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusy(false, null);
				JOptionPane.showMessageDialog(ShoppingCartDialog.this,
						Errors.friendly(error), "提交失败", JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	/**
	 * 通知主窗口刷新购物车件数。
	 */
	private void notifyParent() {
		if (parentFrame instanceof MainFrame) {
			((MainFrame) parentFrame).refreshCartCount();
			((MainFrame) parentFrame).refreshPending();
		}
	}

	/**
	 * 切换忙碌状态。
	 *
	 * @param running 是否请求中
	 * @param message 总价区提示，null 表示按数据重绘
	 */
	private void setBusy(boolean running, String message) {
		busy = running;
		submitButton.setEnabled(!running && !lines.isEmpty());
		clearButton.setEnabled(!running && !lines.isEmpty());
		closeButton.setEnabled(!running);
		table.setEnabled(!running);
		if (message != null) {
			totalLabel.setText(message);
		}
	}

	/**
	 * 表格模型。
	 */
	private class CartTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		static final int COL_PRODUCT = 0;
		static final int COL_PRICE = 1;
		static final int COL_QUANTITY = 2;
		static final int COL_SUBTOTAL = 3;

		private final String[] columns = { "药品名称", "单价", "数量", "小计" };

		private List<CartLineDTO> rows = new ArrayList<CartLineDTO>();

		/**
		 * 替换数据。
		 *
		 * @param newRows 数据
		 */
		void setLines(List<CartLineDTO> newRows) {
			rows = newRows;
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

		public boolean isCellEditable(int rowIndex, int columnIndex) {
			return columnIndex == COL_QUANTITY && !busy;
		}

		public Class<?> getColumnClass(int columnIndex) {
			return columnIndex == COL_QUANTITY ? Integer.class : String.class;
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			CartLineDTO line = rows.get(rowIndex);
			ProductDTO product = line.getProduct();
			switch (columnIndex) {
			case COL_PRODUCT:
				return product == null ? "（商品已下架）" : product.getName();
			case COL_PRICE:
				return product == null ? "-" : "￥" + money(product.getPriceCents());
			case COL_QUANTITY:
				return line.getQuantity();
			default:
				return product == null ? "-" : "￥" + money(product.getPriceCents() * line.getQuantity());
			}
		}

		public void setValueAt(Object value, int rowIndex, int columnIndex) {
			if (columnIndex != COL_QUANTITY) {
				return;
			}
			int quantity = 1;
			if (value instanceof Number) {
				quantity = ((Number) value).intValue();
			} else if (value != null) {
				try {
					quantity = Integer.parseInt(value.toString().trim());
				} catch (NumberFormatException ignored) {
					quantity = 1;
				}
			}
			changeQuantity(rowIndex, quantity);
		}

		/**
		 * 分转元文本。
		 *
		 * @param cents 分
		 * @return 两位小数
		 */
		private String money(long cents) {
			return BigDecimal.valueOf(cents, 2).setScale(2, RoundingMode.HALF_UP).toPlainString();
		}
	}

	/**
	 * 微调框单元格编辑器。
	 */
	private static class SpinnerEditor extends javax.swing.DefaultCellEditor {

		private static final long serialVersionUID = 1L;

		/**
		 * 构造。
		 *
		 * @param numberModel 数字模型
		 */
		SpinnerEditor(SpinnerNumberModel numberModel) {
			super(new javax.swing.JTextField());
			final JSpinner spinner = new JSpinner(numberModel);
			this.editorComponent = spinner;
			spinner.addChangeListener(new javax.swing.event.ChangeListener() {
				public void stateChanged(javax.swing.event.ChangeEvent event) {
					stopCellEditing();
				}
			});
		}

		@Override
		public Object getCellEditorValue() {
			return ((JSpinner) editorComponent).getValue();
		}

		@Override
		public java.awt.Component getTableCellEditorComponent(JTable table, Object value,
				boolean isSelected, int row, int column) {
			JSpinner spinner = (JSpinner) editorComponent;
			int current = value instanceof Number ? ((Number) value).intValue() : 1;
			spinner.setValue(Math.max(0, current));
			return spinner;
		}
	}
}
