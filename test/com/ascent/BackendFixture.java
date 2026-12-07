package com.ascent;

import com.ascent.common.Role;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.RegisterRequest;
import com.ascent.common.dto.UserDTO;
import com.ascent.dao.OrderDao;
import com.ascent.dao.ProductDao;
import com.ascent.dao.UserDao;
import com.ascent.store.FileStore;
import com.ascent.server.RequestDispatcher;
import com.ascent.server.CustomerOperations;
import com.ascent.server.V2Dispatcher;
import com.ascent.server.TokenSessions;
import com.ascent.service.*;

import java.nio.file.Path;

/** 所有 W2 测试使用临时文件存储，不接触正式运行数据。 */
public final class BackendFixture {
    public final FileStore store;
    public final ProductService products;
    public final OrderService orders;
    public final AuthService auth;
    public final CartService carts;
    public final RefundService refunds;
    public final SupportService support;
    public final FulfillmentService fulfillment;
    public final ReviewService reviews;
    public final InventoryService inventory;
    public final StatisticsService statistics;
    public final RequestDispatcher dispatcher;
    public final V2Dispatcher v2;
    public final UserDTO user;
    public final UserDTO other;
    public final UserDTO admin;

    public BackendFixture(Path directory) throws Exception {
        store = new FileStore(directory.resolve("backend.bin").toString());
        UserDao users = new UserDao(store);
        auth = new AuthService(users);
        products = new ProductService(new ProductDao(store));
        orders = new OrderService(new OrderDao(store));
        carts = new CartService(store);
        refunds = new RefundService(store);
        support = new SupportService(store);
        fulfillment = new FulfillmentService(store);
        reviews = new ReviewService(store);
        inventory = new InventoryService(store);
        statistics = new StatisticsService(store);
        CustomerOperations customer = new CustomerOperations(carts, refunds, support, fulfillment, reviews, inventory, statistics);
        dispatcher = new RequestDispatcher(auth, products, orders, customer);
        v2 = new V2Dispatcher(auth, products, orders, new TokenSessions(), customer);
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
