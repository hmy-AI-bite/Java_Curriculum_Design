package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.AbstractTableModel;

import com.ascent.client.ReviewController;
import com.ascent.client.Session;
import com.ascent.common.dto.ProductReviewDTO;
import com.ascent.common.dto.ReviewPageDTO;
import com.ascent.common.dto.ReviewQuery;
import com.ascent.common.dto.ReviewRequest;
import com.ascent.shared.dto.ProductDto;

/** 商品评价：查看（公开接口）与提交（需登录、有订单）。 */
@SuppressWarnings("serial")
public final class ReviewDialog extends JDialog {

	private final Session session;
	private final ReviewController reviews;
	private final ProductDto product;
	private final long orderId;
	private final String productName;
	private final boolean writable;

	private ReviewTableModel model;
	private JLabel summary;
	private JTextArea contentArea;
	private JComboBox<String> ratingBox;
	private JButton submitButton;

	/**
	 * 只读查看某商品的评价。
	 *
	 * @param owner   父窗口
	 * @param reviews 评价控制器
	 * @param product 商品
	 */
	public static void showForProduct(java.awt.Window owner, ReviewController reviews, ProductDto product) {
		createForProduct(owner, reviews, product).setVisible(true);
	}

	/**
	 * 构建只读评价窗口但不显示（便于外部控制显示时机）。
	 *
	 * @param owner   父窗口
	 * @param reviews 评价控制器
	 * @param product 商品
	 * @return 窗口
	 */
	public static ReviewDialog createForProduct(java.awt.Window owner, ReviewController reviews,
			ProductDto product) {
		return new ReviewDialog(owner, null, reviews, product, 0L,
				product == null ? "" : product.getName());
	}

	/**
	 * 为订单中的商品写评价（同时可看已有评价）。
	 *
	 * @param owner       父窗口
	 * @param session     会话
	 * @param reviews     评价控制器
	 * @param orderId     订单主键
	 * @param productId   商品主键
	 * @param productName 商品名
	 */
	public static void showForOrder(java.awt.Window owner, Session session, ReviewController reviews, long orderId,
			long productId, String productName) {
		ProductDto product = new ProductDto();
		product.setId((int) productId);
		product.setName(productName);
		new ReviewDialog(owner, session, reviews, product, orderId, productName).setVisible(true);
	}

	private ReviewDialog(java.awt.Window owner, Session session, ReviewController reviews, ProductDto product,
			long orderId, String productName) {
		super(owner, "商品评价" + (productName == null || productName.isEmpty() ? "" : " - " + productName),
				java.awt.Dialog.ModalityType.APPLICATION_MODAL);
		this.session = session;
		this.reviews = reviews;
		this.product = product;
		this.orderId = orderId;
		this.productName = productName;
		this.writable = session != null && orderId > 0;
		buildGui();
		setSize(640, writable ? 560 : 430);
		setMinimumSize(new Dimension(560, 380));
		setLocationRelativeTo(owner);
		loadReviews();
	}

	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(0, 8));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

		JPanel header = new JPanel(new BorderLayout());
		JLabel title = new JLabel(writable ? "评价与我的订单" : "商品评价");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
		summary = new JLabel("正在加载...");
		header.add(title, BorderLayout.WEST);
		header.add(summary, BorderLayout.EAST);
		root.add(header, BorderLayout.NORTH);

		model = new ReviewTableModel();
		JTable table = new JTable(model);
		table.setRowHeight(26);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);
		JScrollPane tableScroll = new JScrollPane(table);
		tableScroll.setPreferredSize(new Dimension(600, 200));

		JPanel center = new JPanel(new BorderLayout(0, 8));
		center.add(tableScroll, BorderLayout.CENTER);
		if (writable) {
			center.add(buildWriteForm(), BorderLayout.SOUTH);
		}
		root.add(center, BorderLayout.CENTER);

		JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		JButton close = new JButton("关闭");
		UiTheme.polish(close);
		close.addActionListener(e -> setVisible(false));
		footer.add(close);
		root.add(footer, BorderLayout.SOUTH);
		setContentPane(root);
	}

	private JPanel buildWriteForm() {
		JPanel form = new JPanel(new BorderLayout(0, 6));
		form.setBorder(BorderFactory.createTitledBorder("发表评价"));

		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
		top.add(new JLabel("评分"));
		ratingBox = new JComboBox<String>(new String[] { "5 分", "4 分", "3 分", "2 分", "1 分" });
		top.add(ratingBox);
		form.add(top, BorderLayout.NORTH);

		contentArea = new JTextArea(3, 40);
		contentArea.setLineWrap(true);
		contentArea.setWrapStyleWord(true);
		form.add(new JScrollPane(contentArea), BorderLayout.CENTER);

		JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		submitButton = new JButton("提交评价");
		UiTheme.polish(submitButton);
		submitButton.addActionListener(e -> submit());
		actions.add(submitButton);
		form.add(actions, BorderLayout.SOUTH);
		return form;
	}

	private void loadReviews() {
		Integer productId = product == null ? null : Integer.valueOf(product.getId());
		if (productId == null || productId.intValue() <= 0) {
			summary.setText("商品信息缺失");
			return;
		}
		summary.setText("正在加载...");
		final long id = productId.longValue();
		AsyncRunner.run(new AsyncRunner.Task<ReviewPageDTO>() {
			public ReviewPageDTO run() throws Exception {
				return reviews.list(new ReviewQuery(id, 0, 1, 50));
			}
		}, new AsyncRunner.Success<ReviewPageDTO>() {
			public void run(ReviewPageDTO page) {
				model.setRows(page == null ? null : page.getRows());
				BigDecimal average = page == null ? null : page.getAverageRating();
				long count = page == null ? 0 : page.getReviewCount();
				summary.setText(count == 0 ? "暂无评价"
						: "共 " + count + " 条，平均 " + (average == null ? "-"
								: average.setScale(1, java.math.RoundingMode.HALF_UP).toPlainString()) + " 分");
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				summary.setText("加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	private void submit() {
		if (busySubmit) {
			return;
		}
		String content = contentArea.getText().trim();
		if (content.isEmpty()) {
			JOptionPane.showMessageDialog(this, "请填写评价内容", "提示", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		final int rating = 5 - ratingBox.getSelectedIndex();
		busySubmit = true;
		submitButton.setEnabled(false);
		AsyncRunner.run(new AsyncRunner.Task<String>() {
			public String run() throws Exception {
				reviews.save(session.token(), new ReviewRequest(orderId, product.getId(), rating, content));
				return "ok";
			}
		}, new AsyncRunner.Success<String>() {
			public void run(String ignored) {
				busySubmit = false;
				submitButton.setEnabled(true);
				contentArea.setText("");
				JOptionPane.showMessageDialog(ReviewDialog.this, "评价已提交", "提示",
						JOptionPane.INFORMATION_MESSAGE);
				loadReviews();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				busySubmit = false;
				submitButton.setEnabled(true);
				JOptionPane.showMessageDialog(ReviewDialog.this, Errors.friendly(error), "提交失败",
						JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	private boolean busySubmit;

	/** 评价表格模型。 */
	private static class ReviewTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		private final String[] columns = { "用户", "评分", "内容", "商家回复", "时间" };
		private List<ProductReviewDTO> rows = new ArrayList<ProductReviewDTO>();

		void setRows(List<ProductReviewDTO> newRows) {
			rows = newRows == null ? new ArrayList<ProductReviewDTO>() : newRows;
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

	static Component spacer(int width, int height) {
		JPanel panel = new JPanel();
		panel.setPreferredSize(new Dimension(width, height));
		return panel;
	}
}
