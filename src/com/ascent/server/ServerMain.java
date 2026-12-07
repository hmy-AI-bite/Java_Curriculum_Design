package com.ascent.server;

import com.ascent.common.Role;
import com.ascent.dao.UserDao;
import com.ascent.dao.ProductDao;
import com.ascent.dao.OrderDao;
import com.ascent.store.FileStore;
import com.ascent.store.LegacyTextImporter;
import com.ascent.common.AppException;
import com.ascent.service.*;

import java.nio.file.Paths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.logging.Logger;

/**
 * 服务端启动入口：认证、商品和订单共用同一份 Java 文件快照。
 *
 * <p>启动顺序：
 * <ol>
 *   <li>读 app.properties；</li>
 *   <li>打开文件存储；</li>
 *   <li>第一次启动时导入旧 UTF-8 文本；</li>
 *   <li>确保有管理员账号；</li>
 *   <li>监听 5150，每个连接交给线程池。</li>
 * </ol>
 *
 * <p>仅绑定本机回环地址（127.0.0.1），由 Swing 客户端连接；此入口不提供 HTTP 网页。</p>
 */
public final class ServerMain {

    private static final Logger LOG = Logger.getLogger(ServerMain.class.getName());

    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();
        FileStore store = new FileStore(config.getStorePath());
        Path oldData = store.getPath().resolveSibling("ascent.db");
        if (!Files.exists(store.getPath()) && Files.exists(oldData)) {
            throw new IOException("检测到旧版数据文件，请先备份并完成文件格式迁移；不会自动重建或覆盖旧数据");
        }

        new LegacyTextImporter(
                store,
                Paths.get(config.getLegacyProduct()),
                Paths.get(config.getLegacyUser()))
                .importIfNeeded();
        seedAdmin(store);

        AuthService authService = new AuthService(new UserDao(store));
        ProductService productService = new ProductService(new ProductDao(store));
        OrderService orderService = new OrderService(new OrderDao(store));
        CustomerOperations customer = new CustomerOperations(new CartService(store), new RefundService(store), new SupportService(store),
                new FulfillmentService(store), new ReviewService(store), new InventoryService(store), new StatisticsService(store));
        RequestDispatcher dispatcher = new RequestDispatcher(authService, productService, orderService, customer);
        V2Dispatcher v2Dispatcher = new V2Dispatcher(authService, productService, orderService, new TokenSessions(), customer);

        try (SocketServer server = new SocketServer(config.getPort(), dispatcher, v2Dispatcher)) {

            LOG.info("AscentSys 服务端已启动: 127.0.0.1:" + server.getPort());
            LOG.info("这是 Java Socket 服务，请启动 Swing v2 客户端；浏览器 HTTP 访问不受支持");
            LOG.info("数据文件: " + store.getPath());

            Thread shutdown = new Thread(() -> {
                LOG.info("正在关闭服务端...");
                try {
                    server.close();
                } catch (Exception ignored) {
                    // 关闭阶段忽略
                }
            }, "ascent-shutdown");
            Runtime.getRuntime().addShutdownHook(shutdown);
            try {
                server.serve();
            } finally {
                try {
                    Runtime.getRuntime().removeShutdownHook(shutdown);
                } catch (IllegalStateException ignored) {
                    // JVM 已进入关闭阶段，正在执行的 hook 会负责关闭连接。
                }
            }
        }
    }

    /**
     * 首次启动创建管理员 admin/admin123。
     *
     * <p>提示：这是课程设计的演示账号；真实项目应该让用户首次登录后强制改密码。
     * seed 只负责“没有 admin 时创建”，不会覆盖已有密码。</p>
     */
    private static void seedAdmin(FileStore store) throws IOException, AppException {
        UserDao userDao = new UserDao(store);
        if (userDao.findByUsername("admin").isPresent()) {
            return;
        }
        String salt = PasswordUtil.newSalt();
        userDao.insert("admin", PasswordUtil.hash("admin123", salt), salt, Role.ADMIN);
        LOG.warning("已创建默认管理员: admin / admin123（请在实际使用前修改）");
    }
}
