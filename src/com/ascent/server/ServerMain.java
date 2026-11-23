package com.ascent.server;

import com.ascent.common.Role;
import com.ascent.dao.UserDao;
import com.ascent.dao.ProductDao;
import com.ascent.dao.OrderDao;
import com.ascent.db.DataMigration;
import com.ascent.db.Database;
import com.ascent.db.SchemaInitializer;
import com.ascent.service.AuthService;
import com.ascent.service.ProductService;
import com.ascent.service.OrderService;
import com.ascent.service.PasswordUtil;

import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.logging.Logger;

/**
 * 服务端启动入口：认证、商品和订单服务共用同一数据库配置。
 *
 * <p>启动顺序：
 * <ol>
 *   <li>读 app.properties；</li>
 *   <li>建表；</li>
 *   <li>第一次启动时把旧 UTF-8 文本迁到 SQLite；</li>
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
        Database database = new Database(config.getDbPath());

        new SchemaInitializer(database).initialize();
        new DataMigration(
                database,
                Paths.get(config.getLegacyProduct()),
                Paths.get(config.getLegacyUser()))
                .migrateIfEmpty();
        seedAdmin(database);

        AuthService authService = new AuthService(new UserDao(database));
        ProductService productService = new ProductService(new ProductDao(database));
        OrderService orderService = new OrderService(new OrderDao(database));
        RequestDispatcher dispatcher = new RequestDispatcher(authService, productService, orderService);
        V2Dispatcher v2Dispatcher = new V2Dispatcher(authService, productService, orderService, new TokenSessions());

        try (SocketServer server = new SocketServer(config.getPort(), dispatcher, v2Dispatcher)) {

            LOG.info("AscentSys 服务端已启动: 127.0.0.1:" + server.getPort());
            LOG.info("这是 Java Socket 服务，请启动 Swing v2 客户端；浏览器 HTTP 访问不受支持");
            LOG.info("数据库: " + database.getUrl());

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
    private static void seedAdmin(Database database) throws SQLException {
        UserDao userDao = new UserDao(database);
        if (userDao.findByUsername("admin").isPresent()) {
            return;
        }
        String salt = PasswordUtil.newSalt();
        userDao.insert("admin", PasswordUtil.hash("admin123", salt), salt, Role.ADMIN);
        LOG.warning("已创建默认管理员: admin / admin123（请在实际使用前修改）");
    }
}
