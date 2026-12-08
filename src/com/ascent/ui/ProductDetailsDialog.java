package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.math.RoundingMode;
import java.net.URL;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

import com.ascent.client.CartController;
import com.ascent.client.ReviewController;
import com.ascent.client.Session;
import com.ascent.common.dto.CartLineDTO;
import com.ascent.shared.dto.ProductDto;

/**
 * 商品详情对话框。
 *
 * <p>
 * “加入购物车”把商品写到服务端购物车（协议 211），成功后关闭窗口并通知
 * 主窗口刷新状态栏；失败（例如库存不足）保留窗口并提示原因。
 * </p>
 *
 * @author ascent
 * @version 2.1
 */
@SuppressWarnings("serial")
public class ProductDetailsDialog extends JDialog {

	/** 商品。 */
	private final ProductDto product;

	/** 会话。 */
	private final Session session;

	/** 购物车控制器。 */
	private final CartController cartController;

	/** 评价控制器（可空）。 */
	private final ReviewController reviews;

	/** 购买数量。 */
	private JSpinner quantitySpinner;

	/** 评分摘要标签。 */
	private JLabel reviewSummaryLabel;

	/** 是否已加入购物车。 */
	private boolean addedToCart;

	/**
	 * 构造。
	 *
	 * @param parent         父窗口
	 * @param product        商品
	 * @param session        会话
	 * @param cartController 购物车控制器
	 * @param reviews        评价控制器（可空）
	 */
	public ProductDetailsDialog(Frame parent, ProductDto product, Session session,
			CartController cartController, ReviewController reviews) {
		super(parent, "药品详细信息 - " + product.getName(), true);
		this.product = product;
		this.session = session;
		this.cartController = cartController;
		this.reviews = reviews;

		buildGui();
		setMinimumSize(new Dimension(520, 340));
		pack();
		setLocationRelativeTo(parent);
		loadReviewSummary();
	}

	/**
	 * 是否已加入购物车。
	 *
	 * @return 加入过返回 true
	 */
	public boolean isAddedToCart() {
		return addedToCart;
	}

	/**
	 * 写入服务端购物车：按输入数量累加，成功后关闭窗口。
	 *
	 * @param button 触发按钮，请求期间禁用
	 */
	private void addToCart(final JButton button) {
		button.setEnabled(false);
		button.setText("正在加入...");
		if (quantitySpinner != null) {
			quantitySpinner.setEnabled(false);
		}
		final int quantity = quantity();
		AsyncRunner.run(new AsyncRunner.Task<List<CartLineDTO>>() {
			public List<CartLineDTO> run() throws Exception {
				return cartController.addQuantity(session.token(), product.getId(), quantity);
			}
		}, new AsyncRunner.Success<List<CartLineDTO>>() {
			public void run(List<CartLineDTO> lines) {
				addedToCart = true;
				setVisible(false);
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				if (quantitySpinner != null) {
					quantitySpinner.setEnabled(true);
				}
				button.setEnabled(true);
				button.setText("加入购物车");
				JOptionPane.showMessageDialog(ProductDetailsDialog.this,
						Errors.friendly(error), "加入购物车失败", JOptionPane.WARNING_MESSAGE);
			}
		}, null);
	}

	/**
	 * 当前输入的数量。
	 *
	 * @return 数量，至少 1
	 */
	private int quantity() {
		Object value = quantitySpinner == null ? null : quantitySpinner.getValue();
		return value instanceof Number ? Math.max(1, ((Number) value).intValue()) : 1;
	}

	/**
	 * 构建界面。
	 */
	private void buildGui() {
		JPanel root = new JPanel(new BorderLayout(12, 12));
		root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
		root.add(buildInfoPanel(), BorderLayout.CENTER);
		root.add(buildImagePanel(), BorderLayout.EAST);
		root.add(buildButtonPanel(), BorderLayout.SOUTH);
		setContentPane(root);
	}

	/**
	 * 左侧信息。
	 *
	 * @return 信息面板
	 */
	private JPanel buildInfoPanel() {
		JPanel info = new JPanel(new GridBagLayout());
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.anchor = GridBagConstraints.WEST;
		gbc.insets = new Insets(4, 0, 4, 12);
		gbc.gridx = 0;
		gbc.gridy = 0;

		addField(info, gbc, "产品名", product.getName(), true);
		addField(info, gbc, "CAS 号", product.getCas(), false);
		addField(info, gbc, "分子式", product.getFormula(), false);
		addField(info, gbc, "规格", product.getSpec(), false);
		addField(info, gbc, "单价", "￥" + product.getPrice()
				.setScale(2, RoundingMode.HALF_UP).toPlainString(), false);
		addField(info, gbc, "库存", product.getStock() + " 件", false);
		addField(info, gbc, "分类", product.getCategory(), false);

		JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.add(info, BorderLayout.NORTH);
		return wrapper;
	}

	/**
	 * 加一行。
	 *
	 * @param grid   网格
	 * @param gbc    约束
	 * @param name   名称
	 * @param value  值
	 * @param strong 是否加粗
	 */
	private void addField(JPanel grid, GridBagConstraints gbc, String name, String value,
			boolean strong) {
		JLabel key = new JLabel(name + "：");
		key.setForeground(new Color(0x66, 0x66, 0x66));
		JLabel val = new JLabel(value == null || value.trim().isEmpty() ? "-" : value);
		if (strong) {
			val.setFont(val.getFont().deriveFont(Font.BOLD, 15f));
		}
		grid.add(key, gbc);
		gbc.gridx = 1;
		grid.add(val, gbc);
		gbc.gridx = 0;
		gbc.gridy++;
	}

	/**
	 * 右侧结构图。
	 *
	 * @return 图片面板
	 */
	private JPanel buildImagePanel() {
		JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBorder(BorderFactory.createTitledBorder("结构图"));

		JLabel picture;
		URL imageUrl = getClass().getResource("/images/" + product.getStructure());
		if (imageUrl == null) {
			picture = new JLabel("（暂无结构图）");
			picture.setForeground(new Color(0x99, 0x99, 0x99));
		} else {
			picture = new JLabel(new ImageIcon(imageUrl));
			picture.setToolTipText(product.getName());
		}
		picture.setAlignmentX(CENTER_ALIGNMENT);

		JScrollPane scroll = new JScrollPane(picture);
		scroll.setBorder(null);
		scroll.setPreferredSize(new Dimension(220, 220));

		panel.add(Box.createVerticalStrut(4));
		panel.add(scroll);
		return panel;
	}

	/**
	 * 底部按钮。
	 *
	 * @return 按钮面板
	 */
	private JPanel buildButtonPanel() {
		JPanel buttons = new JPanel();
		JButton closeButton = new JButton("关闭");
		JButton reviewButton = new JButton("查看评价");
		JButton addButton = new JButton("加入购物车");
		UiTheme.polish(closeButton);
		UiTheme.polish(reviewButton);
		UiTheme.polish(addButton);
		addButton.setPreferredSize(new Dimension(110, 30));
		reviewButton.setEnabled(reviews != null);

		int upper = Math.max(1, product.getStock());
		quantitySpinner = new JSpinner(new SpinnerNumberModel(1, 1, upper, 1));
		quantitySpinner.setPreferredSize(new Dimension(64, 28));

		reviewSummaryLabel = new JLabel(reviews == null ? "" : "加载评分…");
		reviewSummaryLabel.setFont(reviewSummaryLabel.getFont().deriveFont(Font.PLAIN, 11f));
		reviewSummaryLabel.setForeground(new Color(0x77, 0x77, 0x77));

		closeButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				setVisible(false);
			}
		});
		reviewButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				ReviewDialog.showForProduct(ProductDetailsDialog.this, reviews, product);
			}
		});
		addButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				addToCart(addButton);
			}
		});

		buttons.add(closeButton);
		buttons.add(reviewSummaryLabel);
		buttons.add(reviewButton);
		buttons.add(new JLabel("数量"));
		buttons.add(quantitySpinner);
		buttons.add(addButton);
		return buttons;
	}

	/**
	 * 异步拉取评分摘要，显示在「查看评价」按钮左侧。
	 */
	private void loadReviewSummary() {
		if (reviews == null) {
			return;
		}
		final long productId = product.getId();
		AsyncRunner.run(new AsyncRunner.Task<com.ascent.common.dto.ReviewPageDTO>() {
			public com.ascent.common.dto.ReviewPageDTO run() throws Exception {
				return reviews.list(new com.ascent.common.dto.ReviewQuery(productId, 0, 1, 1));
			}
		}, new AsyncRunner.Success<com.ascent.common.dto.ReviewPageDTO>() {
			public void run(com.ascent.common.dto.ReviewPageDTO page) {
				if (page == null || page.getReviewCount() <= 0) {
					reviewSummaryLabel.setText("暂无评价");
				} else {
					reviewSummaryLabel.setText("共 " + page.getReviewCount() + " 条 · 平均 "
							+ page.getAverageRating()
									.setScale(1, RoundingMode.HALF_UP).toPlainString() + " 分");
				}
			}
		}, null, null);
	}
}
