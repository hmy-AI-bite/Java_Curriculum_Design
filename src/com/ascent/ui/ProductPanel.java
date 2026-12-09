package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.AbstractTableModel;

import com.ascent.client.CartController;
import com.ascent.client.OrderController;
import com.ascent.client.ProductController;
import com.ascent.client.ReviewController;
import com.ascent.client.Session;
import com.ascent.client.SupportController;
import com.ascent.shared.dto.ProductDto;

/**
 * 商品面板。
 *
 * <p>
 * 顶部选分类和搜索，中间表格，右侧预览，底部操作按钮。所有数据都来自
 * {@link ProductController}，购物车状态来自 {@link Session}。
 * </p>
 *
 * <p>
 * 搜索走后端（{@code OP_SEARCH_PRODUCTS}），回车或点“搜索”触发；
 * 关键字清空后自动回到当前分类。
 * </p>
 *
 * @author ascent
 * @version 2.0
 */
@SuppressWarnings("serial")
public class ProductPanel extends JPanel {

	/** 父窗口。 */
	private final MainFrame parentFrame;

	/** 商品控制器。 */
	private final ProductController controller;

	/** 订单控制器。 */
	private final OrderController orderController;

	/** 购物车控制器。 */
	private final CartController cartController;

	/** 评价控制器。 */
	private final ReviewController reviews;

	/** 售后控制器。 */
	private final SupportController support;

	/** 会话。 */
	private final Session session;

	/** 分类下拉。 */
	private JComboBox<String> categoryComboBox;

	/** 表格。 */
	private JTable productTable;

	/** 表格模型。 */
	private ProductTableModel tableModel;

	/** 搜索框。 */
	private JTextField searchField;

	/** 搜索范围下拉（名称 / CAS / 分子式）。 */
	private JComboBox<String> searchScopeComboBox;

	/** 排序下拉。 */
	private JComboBox<String> sortComboBox;

	/** 缓存：服务器返回的全部商品，过滤和排序都在这份数据上做。 */
	private List<ProductDto> cachedProducts = new ArrayList<ProductDto>();

	/** 评分摘要缓存：商品 id → “4.9(12)”。 */
	private final java.util.Map<Long, String> ratingCache = new java.util.concurrent.ConcurrentHashMap<Long, String>();

	/** 状态文字。 */
	private JLabel statusLabel;

	/** 预览面板。 */
	private ProductPreviewPanel previewPanel;

	/** 详情按钮。 */
	private JButton detailsButton;

	/** 清空筛选按钮。 */
	private JButton clearButton;

	/** 退出按钮。 */
	private JButton exitButton;

	/** 购物车按钮。 */
	private JButton shoppingButton;

	/** 当前展示的商品。 */
	private List<ProductDto> products = new ArrayList<ProductDto>();

	/** 是否请求中。 */
	private boolean busy;

	/**
	 * 构造商品面板。
	 *
	 * @param parentFrame     主窗口
	 * @param controller      商品控制器
	 * @param orderController 订单控制器
	 * @param cartController  购物车控制器
	 */
	public ProductPanel(MainFrame parentFrame, ProductController controller,
			OrderController orderController, CartController cartController,
			ReviewController reviews, SupportController support) {
		this.parentFrame = parentFrame;
		this.controller = controller;
		this.orderController = orderController;
		this.cartController = cartController;
		this.reviews = reviews;
		this.support = support;
		this.session = parentFrame.session;
		buildGui();
		statusLabel.setText("正在连接数据服务器...");
	}

	/**
	 * 构建界面。
	 */
	private void buildGui() {
		setLayout(new BorderLayout(0, 8));
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		add(buildTopBar(), BorderLayout.NORTH);
		add(buildCenter(), BorderLayout.CENTER);
		add(buildBottomBar(), BorderLayout.SOUTH);
		updateButtonState();
	}

	/**
	 * 顶部工具条。
	 *
	 * @return 工具条
	 */
	private JPanel buildTopBar() {
		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));

		categoryComboBox = new JComboBox<String>();
		categoryComboBox.setPreferredSize(new Dimension(150, 28));
		categoryComboBox.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				if (!busy) {
					reloadProducts();
				}
			}
		});

		searchField = new JTextField(14);
		UiTheme.polish(searchField);
		searchField.setToolTipText("输入关键字，回车搜索；范围可选全部字段 / 名称 / CAS 号 / 分子式");
		searchField.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				doSearch();
			}
		});

		searchScopeComboBox = new JComboBox<String>(
				new String[] { "全部字段", "名称", "CAS 号", "分子式" });
		searchScopeComboBox.setPreferredSize(new Dimension(96, 28));
		searchScopeComboBox.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				if (!busy) {
					applyFilters();
				}
			}
		});

		JButton searchButton = new JButton("搜索");
		UiTheme.polish(searchButton);
		searchButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				doSearch();
			}
		});

		sortComboBox = new JComboBox<String>(new String[] { "默认顺序", "价格从低到高", "价格从高到低",
				"库存从低到高", "库存从高到低", "规格从低到高", "规格从高到低" });
		sortComboBox.setPreferredSize(new Dimension(132, 28));
		sortComboBox.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				// 排序只依赖本地缓存，加载中也要立即生效，否则用户会以为“没反应”
				applyFilters();
			}
		});

		JButton refreshButton = new JButton("刷新");
		UiTheme.polish(refreshButton);
		refreshButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				loadCategories();
			}
		});

		top.add(new JLabel("商品分类"));
		top.add(categoryComboBox);
		top.add(Box.createHorizontalStrut(10));
		top.add(new JLabel("搜索"));
		top.add(searchField);
		top.add(searchScopeComboBox);
		top.add(searchButton);
		top.add(Box.createHorizontalStrut(10));
		top.add(new JLabel("排序"));
		top.add(sortComboBox);
		top.add(Box.createHorizontalStrut(10));
		top.add(refreshButton);
		return top;
	}

	/**
	 * 中间区域。
	 *
	 * @return 面板
	 */
	private JPanel buildCenter() {
		JPanel center = new JPanel(new BorderLayout(0, 4));

		statusLabel = new JLabel(" ");
		statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 12f));
		statusLabel.setForeground(new Color(0x66, 0x66, 0x66));
		center.add(statusLabel, BorderLayout.NORTH);

		tableModel = new ProductTableModel(ratingCache);
		productTable = new JTable(tableModel);
		productTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		productTable.setRowHeight(26);
		productTable.setFillsViewportHeight(true);
		// 排序统一由顶部「排序」下拉负责，禁用表头点击排序，避免两套排序互相覆盖
		productTable.setAutoCreateRowSorter(false);
		int[] widths = { 150, 110, 70, 90, 60, 70, 70 };
		for (int i = 0; i < widths.length && i < productTable.getColumnModel().getColumnCount(); i++) {
			productTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
		}
		productTable.getTableHeader().setReorderingAllowed(false);
		productTable.getSelectionModel().addListSelectionListener(new ProductSelectionListener());

		previewPanel = new ProductPreviewPanel();

		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
				new JScrollPane(productTable), new JScrollPane(previewPanel));
		split.setResizeWeight(0.68);
		split.setBorder(null);
		split.setDividerSize(6);
		center.add(split, BorderLayout.CENTER);
		return center;
	}

	/**
	 * 底部按钮。
	 *
	 * @return 按钮面板
	 */
	private JPanel buildBottomBar() {
		JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
		shoppingButton = new JButton("查看购物车");
		detailsButton = new JButton("查看详情");
		clearButton = new JButton("清空筛选");
		exitButton = new JButton("退出");
		for (JButton button : new JButton[] { shoppingButton, detailsButton, clearButton, exitButton }) {
			UiTheme.polish(button);
			bottom.add(button);
		}

		shoppingButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				openShoppingCart();
			}
		});
		detailsButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				showDetails();
			}
		});
		clearButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				searchField.setText("");
				if (categoryComboBox.getItemCount() > 0) {
					categoryComboBox.setSelectedIndex(0);
				}
				reloadProducts();
			}
		});
		exitButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				parentFrame.exit();
			}
		});
		return bottom;
	}

	// ------------------------------------------------------------ 数据

	/**
	 * 加载分类，完成后自动加载商品。
	 */
	public void loadCategories() {
		if (busy) {
			return;
		}
		setBusyState(true, "正在加载商品分类...");
		AsyncRunner.run(new AsyncRunner.Task<List<String>>() {
			public List<String> run() throws Exception {
				return controller.loadCategories();
			}
		}, new AsyncRunner.Success<List<String>>() {
			public void run(List<String> categories) {
				setBusyState(false);
				fillCategories(categories);
				statusLabel.setText("共 " + (categories == null ? 0 : categories.size()) + " 个分类");
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				setBusyState(false);
				statusLabel.setText("加载分类失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/**
	 * 填充分类下拉，期间摘掉监听器避免重复请求。
	 *
	 * @param categories 分类
	 */
	private void fillCategories(List<String> categories) {
		ActionListener[] listeners = categoryComboBox.getActionListeners();
		for (ActionListener listener : listeners) {
			categoryComboBox.removeActionListener(listener);
		}
		categoryComboBox.removeAllItems();
		categoryComboBox.addItem(ProductController.ALL_CATEGORIES);
		if (categories != null) {
			for (String category : categories) {
				categoryComboBox.addItem(category);
			}
		}
		categoryComboBox.setSelectedIndex(0);
		for (ActionListener listener : listeners) {
			categoryComboBox.addActionListener(listener);
		}
		loadAllProducts();
	}

	/**
	 * 分类变化：在本地缓存上重新过滤，不再请求服务器。
	 */
	private void reloadProducts() {
		applyFilters();
	}

	/**
	 * 加载商品。
	 *
	 * <p>
	 * 统一拉全部商品放进缓存，分类过滤、关键字搜索、排序都在本地做，
	 * 这样切换分类或排序时不用等网络。以后后端提供字段化搜索接口时，
	 * 只需把 {@link #loadAllProducts()} 换成带条件的服务端查询。
	 * </p>
	 *
	 * @param category 兼容旧调用，忽略
	 */
	public void loadProducts(final String category) {
		loadAllProducts();
	}

	/**
	 * 从服务器拉取全部商品到缓存。
	 */
	private void loadAllProducts() {
		if (busy) {
			return;
		}
		setBusyState(true, "正在加载商品...");
		AsyncRunner.run(new AsyncRunner.Task<java.util.List<ProductDto>>() {
			public java.util.List<ProductDto> run() throws Exception {
				return controller.loadProducts(ProductController.ALL_CATEGORIES);
			}
		}, new AsyncRunner.Success<java.util.List<ProductDto>>() {
			public void run(java.util.List<ProductDto> list) {
				cachedProducts = list == null ? new ArrayList<ProductDto>() : list;
				setBusyState(false);
				applyFilters();
				loadRatings();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				cachedProducts = new ArrayList<ProductDto>();
				setBusyState(false);
				applyFilters();
				statusLabel.setText("加载失败：" + Errors.friendly(error));
			}
		}, null);
	}

	/**
	 * 批量拉取每个商品的评分摘要，失败不影响主列表。
	 */
	private void loadRatings() {
		if (reviews == null || cachedProducts.isEmpty()) {
			return;
		}
		final java.util.List<ProductDto> snapshot = new ArrayList<ProductDto>(cachedProducts);
		AsyncRunner.run(new AsyncRunner.Task<java.util.Map<Long, String>>() {
			public java.util.Map<Long, String> run() {
				java.util.Map<Long, String> result = new java.util.HashMap<Long, String>();
				for (ProductDto product : snapshot) {
					try {
						com.ascent.common.dto.ReviewPageDTO page = reviews.list(
								new com.ascent.common.dto.ReviewQuery(product.getId(), 0, 1, 1));
						if (page != null && page.getReviewCount() > 0) {
							result.put(Long.valueOf(product.getId()),
									page.getAverageRating().setScale(1, RoundingMode.HALF_UP).toPlainString()
											+ "(" + page.getReviewCount() + ")");
						}
					} catch (Exception ignored) {
						// 单个商品查不到评分不影响列表
					}
				}
				return result;
			}
		}, new AsyncRunner.Success<java.util.Map<Long, String>>() {
			public void run(java.util.Map<Long, String> result) {
				ratingCache.clear();
				ratingCache.putAll(result);
				tableModel.fireTableDataChanged();
			}
		}, null, null);
	}

	/**
	 * 搜索：选了具体字段时交给服务端 107，其余情况在本地缓存上过滤。
	 *
	 * <p>
	 * 107 不返回分类过滤，也不带排序，所以结果回来后仍在本地套用
	 * 分类、排序和状态文案，保证两种搜索路径表现一致。
	 * </p>
	 */
	private void doSearch() {
		String keyword = searchField == null ? "" : searchField.getText().trim();
		String scope = searchScopeComboBox == null ? "全部字段"
				: String.valueOf(searchScopeComboBox.getSelectedItem());
		final String field = scopeToField(scope);
		if (keyword.isEmpty() || "all".equals(field)) {
			applyFilters();
			return;
		}
		final String targetKeyword = keyword;
		AsyncRunner.run(new AsyncRunner.Task<List<ProductDto>>() {
			public List<ProductDto> run() throws Exception {
				return controller.searchByField(field, targetKeyword);
			}
		}, new AsyncRunner.Success<List<ProductDto>>() {
			public void run(List<ProductDto> result) {
				cachedProducts = new ArrayList<ProductDto>(result);
				applyFilters();
			}
		}, new AsyncRunner.Failure() {
			public void run(Exception error) {
				statusLabel.setText("服务端搜索失败，已退回本地过滤：" + Errors.friendly(error));
				applyFilters();
			}
		}, null);
	}

	/**
	 * 把搜索范围下拉的文案映射成 107 的字段名。
	 *
	 * @param scope 下拉文案
	 * @return all / name / cas / formula
	 */
	private static String scopeToField(String scope) {
		if ("名称".equals(scope)) {
			return "name";
		}
		if ("CAS 号".equals(scope) || "CAS号".equals(scope)) {
			return "cas";
		}
		if ("分子式".equals(scope)) {
			return "formula";
		}
		return "all";
	}

	/**
	 * 按分类、关键字、排序计算当前要显示的行。
	 */
	private void applyFilters() {
		String keyword = searchField == null ? "" : searchField.getText().trim();
		String scope = searchScopeComboBox == null ? "全部字段"
				: String.valueOf(searchScopeComboBox.getSelectedItem());
		Object categoryItem = categoryComboBox == null ? null : categoryComboBox.getSelectedItem();
		String category = categoryItem == null ? ProductController.ALL_CATEGORIES : categoryItem.toString();

		ProductDto before = selectedProduct();
		Long selectedId = before == null ? null : Long.valueOf(before.getId());

		List<ProductDto> visible = new ArrayList<ProductDto>();
		for (ProductDto product : cachedProducts) {
			if (!ProductController.ALL_CATEGORIES.equals(category)
					&& !category.equals(product.getCategory())) {
				continue;
			}
			if (!keyword.isEmpty() && !matches(product, scope, keyword)) {
				continue;
			}
			visible.add(product);
		}
		sortProducts(visible);

		products = visible;
		tableModel.setProducts(visible);
		statusLabel.setText(buildStatus(visible.size(), keyword, scope));
		if (!visible.isEmpty()) {
			int index = 0;
			if (selectedId != null) {
				for (int i = 0; i < visible.size(); i++) {
					if (visible.get(i).getId() == selectedId.longValue()) {
						index = i;
						break;
					}
				}
			}
			productTable.setRowSelectionInterval(index, index);
		} else {
			previewPanel.clear();
		}
		updateButtonState();
	}

	/**
	 * 判断商品是否命中关键字。
	 *
	 * @param product 商品
	 * @param scope   搜索范围
	 * @param keyword 关键字（已转小写）
	 * @return 命中返回 true
	 */
	private static boolean matches(ProductDto product, String scope, String keyword) {
		String text = keyword.toLowerCase();
		if ("名称".equals(scope)) {
			return contains(product.getName(), text);
		}
		if ("CAS 号".equals(scope)) {
			return contains(product.getCas(), text);
		}
		if ("分子式".equals(scope)) {
			return contains(product.getFormula(), text);
		}
		return contains(product.getName(), text) || contains(product.getCas(), text)
				|| contains(product.getFormula(), text);
	}

	/**
	 * 大小写无关的包含判断。
	 *
	 * @param value 原值
	 * @param text  小写关键字
	 * @return 包含返回 true
	 */
	private static boolean contains(String value, String text) {
		return value != null && value.toLowerCase().contains(text);
	}

	/**
	 * 按排序下拉对列表排序。
	 *
	 * @param list 列表
	 */
	private void sortProducts(List<ProductDto> list) {
		int index = sortComboBox == null ? 0 : sortComboBox.getSelectedIndex();
		java.util.Comparator<ProductDto> comparator;
		switch (index) {
		case 1:
			comparator = byPrice();
			break;
		case 2:
			comparator = byPrice().reversed();
			break;
		case 3:
			comparator = byStock();
			break;
		case 4:
			comparator = byStock().reversed();
			break;
		case 5:
			comparator = bySpec();
			break;
		case 6:
			comparator = bySpec().reversed();
			break;
		default:
			return;
		}
		java.util.Collections.sort(list, comparator);
	}

	/**
	 * 价格比较。
	 *
	 * @return 比较器
	 */
	private static java.util.Comparator<ProductDto> byPrice() {
		return new java.util.Comparator<ProductDto>() {
			public int compare(ProductDto left, ProductDto right) {
				return left.getPrice().compareTo(right.getPrice());
			}
		};
	}

	/**
	 * 库存比较。
	 *
	 * @return 比较器
	 */
	private static java.util.Comparator<ProductDto> byStock() {
		return new java.util.Comparator<ProductDto>() {
			public int compare(ProductDto left, ProductDto right) {
				return Integer.compare(left.getStock(), right.getStock());
			}
		};
	}

	/**
	 * 规格比较：按规格里的数字比较，解析不出数字的排在最后。
	 *
	 * @return 比较器
	 */
	private static java.util.Comparator<ProductDto> bySpec() {
		return new java.util.Comparator<ProductDto>() {
			public int compare(ProductDto left, ProductDto right) {
				return Double.compare(specValue(left.getSpec()), specValue(right.getSpec()));
			}
		};
	}

	/**
	 * 取规格里的数字（例如 280g → 280）。
	 *
	 * @param spec 规格
	 * @return 数值；解析失败返回最大值
	 */
	private static double specValue(String spec) {
		if (spec == null) {
			return Double.MAX_VALUE;
		}
		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("(\\d+(?:\\.\\d+)?)").matcher(spec);
		return matcher.find() ? Double.parseDouble(matcher.group(1)) : Double.MAX_VALUE;
	}

	/**
	 * 拼状态文字。
	 *
	 * @param count   条数
	 * @param keyword 关键字
	 * @param scope   搜索范围
	 * @return 状态文字
	 */
	private String buildStatus(int count, String keyword, String scope) {
		StringBuilder text = new StringBuilder("共 ").append(count).append(" 个商品");
		if (!keyword.isEmpty()) {
			text.append("，关键字“").append(keyword).append("”（").append(scope).append("）");
		}
		int sortIndex = sortComboBox == null ? 0 : sortComboBox.getSelectedIndex();
		if (sortIndex > 0) {
			text.append("，").append(sortComboBox.getSelectedItem());
		}
		return text.toString();
	}
	/**
	 * 当前选中商品。
	 *
	 * @return 商品，未选中返回 null
	 */
	private ProductDto selectedProduct() {
		int viewRow = productTable.getSelectedRow();
		if (viewRow < 0) {
			return null;
		}
		int modelRow = productTable.convertRowIndexToModel(viewRow);
		if (modelRow < 0 || modelRow >= products.size()) {
			return null;
		}
		return products.get(modelRow);
	}

	/**
	 * 打开详情。
	 */
	private void showDetails() {
		ProductDto product = selectedProduct();
		if (product == null) {
			return;
		}
		ProductDetailsDialog dialog = new ProductDetailsDialog(parentFrame, product, session,
				cartController, reviews);
		dialog.setVisible(true);
		if (dialog.isAddedToCart()) {
			parentFrame.refreshCartCount();
			updateButtonState();
		}
	}

	/**
	 * 打开购物车。
	 */
	public void openShoppingCart() {
		ShoppingCartDialog dialog = new ShoppingCartDialog(parentFrame, session, cartController);
		dialog.setVisible(true);
		parentFrame.refreshCartCount();
		parentFrame.refreshPending();
		updateButtonState();
	}

	/**
	 * 设置忙碌状态。
	 *
	 * @param running 是否忙碌
	 * @param message 状态文字
	 */
	private void setBusyState(boolean running, String message) {
		busy = running;
		if (statusLabel != null && message != null) {
			statusLabel.setText(message);
		}
		setCursor(Cursor.getPredefinedCursor(running ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
		updateButtonState();
	}

	/**
	 * 设置忙碌状态。
	 *
	 * @param running 是否忙碌
	 */
	private void setBusyState(boolean running) {
		setBusyState(running, null);
	}

	/**
	 * 更新按钮可用性。
	 */
	private void updateButtonState() {
		boolean selected = productTable != null && productTable.getSelectedRow() >= 0;
		if (detailsButton != null) {
			detailsButton.setEnabled(selected && !busy);
		}
		if (clearButton != null) {
			clearButton.setEnabled(!busy);
		}
		if (shoppingButton != null) {
			shoppingButton.setEnabled(!busy);
		}
		if (exitButton != null) {
			exitButton.setEnabled(!busy);
		}
	}

	/**
	 * 表格选中变化。
	 */
	class ProductSelectionListener implements ListSelectionListener {
		public void valueChanged(ListSelectionEvent event) {
			if (event.getValueIsAdjusting()) {
				return;
			}
			updateButtonState();
			ProductDto product = selectedProduct();
			if (product == null) {
				previewPanel.clear();
			} else {
				previewPanel.showProduct(product);
			}
		}
	}

	/**
	 * 表格模型。
	 */
	static class ProductTableModel extends AbstractTableModel {

		private static final long serialVersionUID = 1L;

		/** 列名。 */
		private static final String[] COLUMNS = { "药品名称", "CAS 号", "规格", "价格", "库存", "分类", "评分" };

		/** 评分摘要缓存：商品 id → “4.9(12)”。 */
		private final java.util.Map<Long, String> ratings;

		/** 数据。 */
		private List<ProductDto> rows = new ArrayList<ProductDto>();

		/**
		 * 构造。
		 *
		 * @param ratings 评分摘要缓存
		 */
		ProductTableModel(java.util.Map<Long, String> ratings) {
			this.ratings = ratings;
		}

		/**
		 * 设置数据。
		 *
		 * @param products 商品
		 */
		void setProducts(List<ProductDto> products) {
			rows = new ArrayList<ProductDto>(products);
			fireTableDataChanged();
		}

		public int getRowCount() {
			return rows.size();
		}

		public int getColumnCount() {
			return COLUMNS.length;
		}

		public String getColumnName(int column) {
			return COLUMNS[column];
		}

		public Object getValueAt(int rowIndex, int columnIndex) {
			ProductDto p = rows.get(rowIndex);
			switch (columnIndex) {
			case 0:
				return p.getName();
			case 1:
				return p.getCas();
			case 2:
				return p.getSpec();
			case 3:
				return "￥" + p.getPrice().setScale(2, RoundingMode.HALF_UP).toPlainString();
			case 4:
				return p.getStock();
			case 5:
				return p.getCategory();
			default:
				String rating = ratings.get(Long.valueOf(p.getId()));
				return rating == null ? "—" : rating;
			}
		}
	}

	/**
	 * 右侧预览。
	 */
	static class ProductPreviewPanel extends JPanel {

		private static final long serialVersionUID = 1L;

		/** 内容。 */
		private final JPanel content = new JPanel();

		/**
		 * 构造。
		 */
		ProductPreviewPanel() {
			setLayout(new BorderLayout());
			setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
			setPreferredSize(new Dimension(260, 100));

			content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
			JScrollPane scroll = new JScrollPane(content);
			scroll.setBorder(null);
			add(scroll, BorderLayout.CENTER);
			clear();
		}

		/**
		 * 展示商品。
		 *
		 * @param product 商品
		 */
		void showProduct(ProductDto product) {
			content.removeAll();

			JLabel name = new JLabel(product.getName());
			name.setFont(name.getFont().deriveFont(Font.BOLD, 15f));
			name.setAlignmentX(LEFT_ALIGNMENT);
			content.add(name);
			content.add(Box.createVerticalStrut(6));

			JPanel grid = new JPanel(new GridBagLayout());
			grid.setAlignmentX(LEFT_ALIGNMENT);
			GridBagConstraints gbc = new GridBagConstraints();
			gbc.anchor = GridBagConstraints.WEST;
			gbc.insets = new Insets(2, 0, 2, 8);
			gbc.gridx = 0;
			gbc.gridy = 0;

			addField(grid, gbc, "CAS 号", product.getCas());
			addField(grid, gbc, "分子式", product.getFormula());
			addField(grid, gbc, "规格", product.getSpec());
			addField(grid, gbc, "价格", "￥" + product.getPrice()
					.setScale(2, RoundingMode.HALF_UP).toPlainString());
			addField(grid, gbc, "库存", product.getStock() + " 件");
			addField(grid, gbc, "分类", product.getCategory());
			content.add(grid);

			URL imageUrl = getClass().getResource("/images/" + product.getStructure());
			JLabel picture;
			if (imageUrl == null) {
				picture = new JLabel("（暂无结构图）");
				picture.setForeground(new Color(0x99, 0x99, 0x99));
			} else {
				picture = new JLabel(new ImageIcon(imageUrl));
				picture.setToolTipText(product.getName());
			}
			picture.setAlignmentX(LEFT_ALIGNMENT);
			content.add(Box.createVerticalStrut(8));
			content.add(picture);

			content.revalidate();
			content.repaint();
		}

		/**
		 * 加一行字段。
		 *
		 * @param grid  网格
		 * @param gbc   约束
		 * @param name  字段名
		 * @param value 值
		 */
		private void addField(JPanel grid, GridBagConstraints gbc, String name, String value) {
			JLabel key = new JLabel(name + "：");
			key.setForeground(new Color(0x66, 0x66, 0x66));
			JLabel val = new JLabel(value == null || value.trim().isEmpty() ? "-" : value);
			grid.add(key, gbc);
			gbc.gridx = 1;
			grid.add(val, gbc);
			gbc.gridx = 0;
			gbc.gridy++;
		}

		/**
		 * 清空。
		 */
		void clear() {
			content.removeAll();
			JLabel empty = new JLabel("选择左侧商品查看详情");
			empty.setForeground(new Color(0x99, 0x99, 0x99));
			content.add(empty);
			content.revalidate();
			content.repaint();
		}
	}
}
