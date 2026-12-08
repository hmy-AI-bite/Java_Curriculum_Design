package com.ascent.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.ascent.client.AuthController;
import com.ascent.client.CartController;
import com.ascent.client.OrderController;
import com.ascent.client.ProductController;
import com.ascent.client.Session;
import com.ascent.client.SocketAuthController;
import com.ascent.client.SocketCartController;
import com.ascent.client.ReviewController;
import com.ascent.client.SocketReviewController;
import com.ascent.client.SocketSupportController;
import com.ascent.client.SupportController;
import com.ascent.client.SocketConnection;
import com.ascent.client.SocketOrderController;
import com.ascent.client.SocketProductController;
import com.ascent.common.dto.CartLineDTO;
import com.ascent.shared.dto.LoginResult;

/**
 * 主窗口。
 *
 * <p>
 * 持有登录后的 {@link Session} 和两个控制器（商品、订单），向下传给商品面板。
 * 注销或退出时统一关闭控制器，避免连接泄漏。
 * </p>
 *
 * @author ascent
 * @version 2.0
 */
@SuppressWarnings("serial")
public class MainFrame extends JFrame {

	/** 页签。 */
	protected JTabbedPane tabbedPane;

	/** 商品面板。 */
	protected ProductPanel productPanel;

	/** 当前会话。 */
	protected final Session session;

	/** 商品控制器。 */
	protected final ProductController productController;

	/** 订单控制器。 */
	protected final OrderController orderController;

	/** 购物车控制器（服务端购物车）。 */
	protected final CartController cartController;

	/** 评价控制器。 */
	protected final ReviewController reviewController;

	/** 售后/工单/管理端控制器。 */
	protected final SupportController supportController;

	/** 认证控制器：断线自动续期时复用。 */
	private final AuthController authController;

	/** 续期锁：多个后台任务同时断线时只登录一次。 */
	private final Object renewLock = new Object();

	/** 购物车总件数，由服务端同步而来，只用于状态栏展示。 */
	protected int cartCount;

	/** 待收货订单数。 */
	protected int pendingShip;

	/** 待评价商品数。 */
	protected int pendingReview;

	/** 有客服回复的工单数。 */
	protected int pendingTicket;

	/** 状态栏。 */
	protected JLabel statusLabel;

	/**
	 * 构造主窗口。
	 *
	 * @param session 登录会话
	 */
	public MainFrame(Session session) {
		if (session == null) {
			throw new IllegalArgumentException("会话不能为空");
		}
		this.session = session;
		this.productController = new SocketProductController();
		this.orderController = new SocketOrderController();
		this.cartController = new SocketCartController();
		this.reviewController = new SocketReviewController();
		this.supportController = new SocketSupportController();
		this.authController = new SocketAuthController();

		// 断线续期：任意连接读到 IO 异常时，用内存里的账号密码重新登录，
		// 换到新 token 后自动重试一次原请求。登录连接本身禁用了续期，不会递归。
		SocketConnection.setRenewer(new SocketConnection.Renewer() {
			public String renew(String oldToken) {
				return renewSession(oldToken);
			}
		});

		setTitle("欢迎使用 AscentSys 药品销售管理系统");
		setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
		setMinimumSize(new Dimension(760, 520));

		buildGui();
		buildMenu();

		setSize(900, 620);
		setLocationRelativeTo(null);
		addWindowListener(new WindowCloser());
		refreshCartCount();
		refreshPending();

		SwingUtilities.invokeLater(new Runnable() {
			public void run() {
				productPanel.loadCategories();
			}
		});
	}

	/**
	 * 构建界面。
	 */
	protected void buildGui() {
		JPanel root = new JPanel(new BorderLayout());

		tabbedPane = new JTabbedPane();
		productPanel = new ProductPanel(this, productController, orderController, cartController,
				reviewController, supportController);
		tabbedPane.addTab("药品", productPanel);
		tabbedPane.setBorder(BorderFactory.createEmptyBorder(2, 4, 4, 4));

		root.add(tabbedPane, BorderLayout.CENTER);
		root.add(buildStatusBar(), BorderLayout.SOUTH);
		setContentPane(root);
	}

	/**
	 * 状态栏。
	 *
	 * @return 状态栏
	 */
	protected JPanel buildStatusBar() {
		JPanel bar = new JPanel(new BorderLayout());
		bar.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0xD0, 0xD0, 0xD0)),
				BorderFactory.createEmptyBorder(4, 8, 4, 8)));

		statusLabel = new JLabel();
		statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 12f));
		statusLabel.setForeground(new Color(0x55, 0x55, 0x55));
		bar.add(statusLabel, BorderLayout.WEST);

		JLabel hint = new JLabel("服务端：localhost:5150   协议 v2");
		hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 12f));
		hint.setForeground(new Color(0x99, 0x99, 0x99));
		bar.add(hint, BorderLayout.EAST);

		refreshStatus();
		return bar;
	}

	/**
	 * 刷新状态栏。
	 */
	public void refreshStatus() {
		if (statusLabel == null) {
			return;
		}
		statusLabel.setText("当前用户：" + session.user().getUsername()
				+ (session.isAdmin() ? "（管理员）" : "")
				+ "    购物车：" + cartCount + " 件"
				+ "    待收货 " + pendingShip + " · 待评价 " + pendingReview + " · 工单回复 " + pendingTicket);
	}

	/**
	 * 当前购物车件数（服务端同步值）。
	 *
	 * @return 件数
	 */
	public int cartCount() {
		return cartCount;
	}

	/**
	 * 从服务端同步购物车件数并刷新状态栏。
	 *
	 * <p>
	 * 购物车已经搬到服务端，本地不再持有商品列表，所以这里只取总数；
	 * 下拉菜单和状态栏都靠它保持最新。失败时静默保留旧值，避免打扰用户。
	 * </p>
	 */
	public void refreshCartCount() {
		AsyncRunner.run(new AsyncRunner.Task<List<CartLineDTO>>() {
			public List<CartLineDTO> run() throws Exception {
				return cartController.list(session.token());
			}
		}, new AsyncRunner.Success<List<CartLineDTO>>() {
			public void run(List<CartLineDTO> lines) {
				int count = 0;
				if (lines != null) {
					for (CartLineDTO line : lines) {
						count += line.getQuantity();
					}
				}
				cartCount = count;
				refreshStatus();
			}
		}, null, null);
	}

	/**
	 * 打开“我的订单”。
	 */
	public void openOrderHistory() {
		OrderHistoryDialog dialog = new OrderHistoryDialog(this, session, orderController,
				reviewController, supportController);
		dialog.setVisible(true);
		refreshPending();
	}

	/**
	 * 打开“我的工单”。
	 */
	public void openTickets() {
		new TicketDialog(this, session, supportController, orderController).setVisible(true);
		refreshPending();
	}

	/**
	 * 汇总“待收货 / 待评价 / 工单回复”三项待办并刷新状态栏。
	 *
	 * <p>
	 * 三个接口串行调用，任意一个失败只把对应项记 0，不影响其他项。
	 * 结果回到 EDT 后再改状态栏，避免并发写 Swing 组件。
	 * </p>
	 */
	public void refreshPending() {
		AsyncRunner.run(new AsyncRunner.Task<int[]>() {
			public int[] run() {
				int[] result = new int[3];
				try {
					List<com.ascent.shared.dto.OrderDto> orders = orderController.listMyOrders(session.token());
					if (orders != null) {
						for (com.ascent.shared.dto.OrderDto order : orders) {
							if ("SHIPPED".equals(order.getStatus())) {
								result[0]++;
							}
						}
					}
				} catch (Exception ignored) {
					// 订单接口失败时按 0 计
				}
				try {
					java.util.Set<Long> reviewed = new java.util.HashSet<Long>();
					List<com.ascent.common.dto.ReviewDTO> mine = reviewController.mine(session.token());
					if (mine != null) {
						for (com.ascent.common.dto.ReviewDTO review : mine) {
							reviewed.add(Long.valueOf(review.getOrderId()));
						}
					}
					List<com.ascent.shared.dto.OrderDto> completed = orderController.listMyOrders(session.token());
					if (completed != null) {
						for (com.ascent.shared.dto.OrderDto order : completed) {
							if ("COMPLETED".equals(order.getStatus()) && !reviewed.contains(Long.valueOf(order.getId()))) {
								result[1]++;
							}
						}
					}
				} catch (Exception ignored) {
					// 评价接口失败时按 0 计
				}
				try {
					List<com.ascent.common.dto.TicketDTO> tickets = supportController.myTickets(session.token());
					if (tickets != null) {
						for (com.ascent.common.dto.TicketDTO ticket : tickets) {
							if ("CLOSED".equals(ticket.getStatus())) {
								continue;
							}
							List<com.ascent.common.dto.TicketMessageDTO> messages = ticket.getMessages();
							if (messages != null && !messages.isEmpty()
									&& messages.get(messages.size() - 1).isAdmin()) {
								result[2]++;
							}
						}
					}
				} catch (Exception ignored) {
					// 工单接口失败时按 0 计
				}
				return result;
			}
		}, new AsyncRunner.Success<int[]>() {
			public void run(int[] result) {
				pendingShip = result[0];
				pendingReview = result[1];
				pendingTicket = result[2];
				refreshStatus();
			}
		}, null, null);
	}

	/**
	 * 打开“管理后台”，仅管理员可用。
	 */
	public void openAdminConsole() {
		if (session == null || !session.isAdmin()) {
			javax.swing.JOptionPane.showMessageDialog(this, "只有管理员才能打开管理后台", "提示",
					javax.swing.JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		new AdminDialog(this, session, supportController, productController, reviewController).setVisible(true);
	}

	/**
	 * 用内存里的账号密码重新登录，并把新 token 写回会话。
	 *
	 * <p>
	 * 由 {@link SocketConnection} 在读到 IO 异常时调用；多个后台任务同时断线时
	 * 只真正登录一次，其它任务直接拿到新 token。
	 * </p>
	 *
	 * @param oldToken 失效的 token
	 * @return 新 token；无法续期返回 null
	 */
	private String renewSession(String oldToken) {
		if (!session.canRelogin()) {
			return null;
		}
		synchronized (renewLock) {
			String current = session.token();
			if (current != null && !current.equals(oldToken)) {
				return current;
			}
			try {
				LoginResult fresh = authController.login(session.username(), session.password());
				session.update(fresh);
				return fresh.getToken();
			} catch (Exception error) {
				return null;
			}
		}
	}

	/**
	 * 菜单栏。
	 */
	protected void buildMenu() {
		JMenuBar myMenuBar = new JMenuBar();

		JMenu fileMenu = new JMenu("文件");
		fileMenu.setMnemonic('f');

		JMenuItem refreshMenuItem = new JMenuItem("刷新商品列表");
		refreshMenuItem.setAccelerator(KeyStroke.getKeyStroke("F5"));
		refreshMenuItem.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				productPanel.loadCategories();
			}
		});
		fileMenu.add(refreshMenuItem);

		JMenuItem cartMenuItem = new JMenuItem("查看购物车");
		cartMenuItem.setAccelerator(KeyStroke.getKeyStroke("ctrl L"));
		cartMenuItem.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				productPanel.openShoppingCart();
			}
		});
		fileMenu.add(cartMenuItem);

		JMenuItem ordersMenuItem = new JMenuItem("我的订单");
		ordersMenuItem.setAccelerator(KeyStroke.getKeyStroke("ctrl O"));
		ordersMenuItem.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				openOrderHistory();
			}
		});
		fileMenu.add(ordersMenuItem);

		JMenuItem ticketsMenuItem = new JMenuItem("我的工单");
		ticketsMenuItem.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				openTickets();
			}
		});
		fileMenu.add(ticketsMenuItem);

		if (session != null && session.isAdmin()) {
			JMenuItem adminMenuItem = new JMenuItem("管理后台");
			adminMenuItem.setAccelerator(KeyStroke.getKeyStroke("ctrl M"));
			adminMenuItem.addActionListener(new ActionListener() {
				public void actionPerformed(ActionEvent event) {
					openAdminConsole();
				}
			});
			fileMenu.add(adminMenuItem);
		}

		fileMenu.addSeparator();

		JMenuItem logoutMenuItem = new JMenuItem("注销并返回登录");
		logoutMenuItem.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent event) {
				logout();
			}
		});
		fileMenu.add(logoutMenuItem);

		JMenuItem exitMenuItem = new JMenuItem("退出");
		exitMenuItem.setMnemonic('x');
		exitMenuItem.setAccelerator(KeyStroke.getKeyStroke("ctrl X"));
		exitMenuItem.addActionListener(new ExitActionListener());
		fileMenu.add(exitMenuItem);

		myMenuBar.add(fileMenu);
		setupLookAndFeelMenu(myMenuBar);

		JMenu helpMenu = new JMenu("帮助");
		helpMenu.setMnemonic('h');
		JMenuItem aboutMenuItem = new JMenuItem("关于");
		aboutMenuItem.setMnemonic('a');
		aboutMenuItem.setAccelerator(KeyStroke.getKeyStroke("ctrl A"));
		aboutMenuItem.addActionListener(new AboutActionListener());
		helpMenu.add(aboutMenuItem);
		myMenuBar.add(helpMenu);

		setJMenuBar(myMenuBar);
	}

	/**
	 * 外观菜单。
	 *
	 * @param theMenuBar 菜单栏
	 */
	protected void setupLookAndFeelMenu(JMenuBar theMenuBar) {
		JMenu lookAndFeelMenu = new JMenu("选项");
		LookAndFeelListener listener = new LookAndFeelListener();
		for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
			JMenuItem item = new JMenuItem(info.getName() + " 外观");
			item.setActionCommand(info.getClassName());
			item.addActionListener(listener);
			lookAndFeelMenu.add(item);
		}
		theMenuBar.add(lookAndFeelMenu);
	}

	/**
	 * 注销：关闭连接，回登录窗口。
	 */
	public void logout() {
		closeResources();
		dispose();
		LoginFrame loginFrame = new LoginFrame();
		loginFrame.setVisible(true);
	}

	/**
	 * 退出程序。
	 */
	public void exit() {
		closeResources();
		setVisible(false);
		dispose();
		System.exit(0);
	}

	/**
	 * 关闭控制器。
	 */
	private void closeResources() {
		productController.close();
		orderController.close();
		cartController.close();
		reviewController.close();
		supportController.close();
		authController.close();
		SocketConnection.setRenewer(null);
	}

	/**
	 * 退出菜单。
	 */
	class ExitActionListener implements ActionListener {
		public void actionPerformed(ActionEvent event) {
			exit();
		}
	}

	/**
	 * 关闭窗口。
	 */
	class WindowCloser extends WindowAdapter {
		public void windowClosing(WindowEvent event) {
			exit();
		}
	}

	/**
	 * 外观切换。
	 */
	class LookAndFeelListener implements ActionListener {
		public void actionPerformed(ActionEvent event) {
			String className = event.getActionCommand();
			if (!UiTheme.change(className, MainFrame.this)) {
				JOptionPane.showMessageDialog(MainFrame.this, "外观切换失败：" + className,
						"提示", JOptionPane.WARNING_MESSAGE);
			}
		}
	}

	/**
	 * 关于。
	 */
	class AboutActionListener implements ActionListener {
		public void actionPerformed(ActionEvent event) {
			String msg = "AscentSys 药品销售管理系统\n"
					+ "Java SE 11 + Swing 课程设计\n\n"
					+ "协议版本：" + com.ascent.shared.Protocol.VERSION + "（商品/购物车/订单/售后/工单/评价/统计）\n"
					+ "服务器地址：127.0.0.1:" + com.ascent.shared.Protocol.DEFAULT_PORT
					+ "（先运行 ServerMain 或 start-all.bat）\n"
					+ "当前用户：" + session.user().getUsername() + (session.isAdmin() ? "（管理员）" : "（普通用户）") + "\n\n"
					+ "常用操作\n"
					+ "  · 搜索框支持按 名称 / CAS 号 / 分子式 过滤，右侧下拉可按价格、库存、规格排序\n"
					+ "  · 商品详情页可指定数量加入购物车；「用户」菜单里有我的订单、我的工单\n"
					+ "  · 订单详情页可确认收货、评价商品、申请售后；管理员在「管理」菜单打开管理后台\n\n"
					+ "演示账号：user1 / 1（普通用户）    admin / admin123（管理员）";
			JOptionPane.showMessageDialog(MainFrame.this, msg, "关于",
					JOptionPane.INFORMATION_MESSAGE);
		}
	}
}
