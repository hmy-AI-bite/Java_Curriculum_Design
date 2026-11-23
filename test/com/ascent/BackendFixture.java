package com.ascent;

import com.ascent.common.Role;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.RegisterRequest;
import com.ascent.common.dto.UserDTO;
import com.ascent.dao.OrderDao;
import com.ascent.dao.ProductDao;
import com.ascent.dao.UserDao;
import com.ascent.db.Database;
import com.ascent.db.SchemaInitializer;
import com.ascent.server.RequestDispatcher;
import com.ascent.server.V2Dispatcher;
import com.ascent.server.TokenSessions;
import com.ascent.service.AuthService;
import com.ascent.service.OrderService;
import com.ascent.service.PasswordUtil;
import com.ascent.service.ProductService;

import java.nio.file.Path;

/** 所有 W2 测试使用真实的临时 SQLite，不接触 data/ascent.db。 */
public final class BackendFixture {
    public final Database database;
    public final ProductService products;
    public final OrderService orders;
    public final AuthService auth;
    public final RequestDispatcher dispatcher;
    public final V2Dispatcher v2;
    public final UserDTO user;
    public final UserDTO other;
    public final UserDTO admin;

    public BackendFixture(Path directory) throws Exception {
        database = new Database(directory.resolve("backend.db").toString());
        new SchemaInitializer(database).initialize();
        UserDao users = new UserDao(database);
        auth = new AuthService(users);
        products = new ProductService(new ProductDao(database));
        orders = new OrderService(new OrderDao(database));
        dispatcher = new RequestDispatcher(auth, products, orders);
        v2 = new V2Dispatcher(auth, products, orders, new TokenSessions());
        user = auth.register(new RegisterRequest("alice", "secret123"));
        other = auth.register(new RegisterRequest("bobby", "secret123"));
        String salt = PasswordUtil.newSalt();
        long adminId = users.insert("admin", PasswordUtil.hash("secret123", salt), salt, Role.ADMIN);
        admin = new UserDTO(adminId, "admin", Role.ADMIN);
    }

    public ProductDTO product(String name, long price, int stock) throws Exception {
        return products.save(new ProductDTO(0, name, "50-78-2", "ss.jpg", "C9H8O4", price, stock, "西药"));
    }
}
