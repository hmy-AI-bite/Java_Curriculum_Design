# AscentSys 药品销售管理系统（Java 课程设计）

按课程最新要求，后端使用 **Java 文件持久化**，不使用 SQL、JDBC 或数据库驱动。
运行时只依赖 Java 标准库；JUnit 仅用于测试。已同步前端 v2 更新，原接口继续兼容，新增业务接口见下方文档。

## 构建与运行

```bash
mvn clean test
mvn package
java -jar target/ascent-server-1.0.0-SNAPSHOT-all.jar
```

在项目根目录运行。入口 `com.ascent.server.ServerMain`，仅监听 `127.0.0.1:5150`。
这是供 Swing 客户端连接的 Java Socket 服务，浏览器不能直接打开网页。
配置在 `src/resources/app.properties`，修改配置后重新打包。

本机未配置 mvn 时：

```powershell
& 'D:/IDEA/IntelliJ IDEA 2026.2.3/plugins/maven-plugin/lib/maven3/bin/mvn.cmd' '-Dmaven.repo.local=I:/AscentSys/.m2/repository' package
```

演示管理员首次自动创建：`admin / admin123`；已有用户不会被覆盖。
旧文本里的 `user1 / 1` 可以登录，新注册密码仍要求 6–64 位。

## 当前架构

```text
Swing 客户端
  → SocketServer / ClientHandler（TCP 对象流）
  → RequestDispatcher / V2Dispatcher（分发与权限）
  ├→ AuthService / ProductService / OrderService → UserDao / ProductDao / OrderDao
  └→ CustomerOperations → CartService / RefundService / SupportService / FulfillmentService / ReviewService / InventoryService / StatisticsService
    → FileStore / StoreState（文件锁、对象序列化、整份原子替换）
  → data/ascent-store.bin
```

- `common`：主线 Request/Response、DTO、数字错误码。
- `shared`：前端 v2 的 Result/token 契约，原样兼容。
- `server`：启动、连接管理、协议识别、会话与鉴权。
- `service`：登录注册、密码哈希、商品、订单、购物车结算、售后退款、客服工单。
  原业务保留 DAO；跨购物车/订单/库存和退款的业务直接共用 FileStore 事务，避免嵌套锁和拆开提交。
- `dao`：用 Map/List 查询和修改用户、商品、订单。
- `store`：Java 标准文件读写、完整快照校验、首次文本导入。
- `test/com/ascent`：业务、重启、写盘失败、并发、权限和真实 Socket 测试。

## 数据如何保存

运行数据是 `data/ascent-store.bin`，由 ObjectOutputStream 写入用户、商品、订单、购物车、退款记录和客服工单集合。
每次修改都在独占锁中读取最新数据、完成校验，再写入同目录临时文件，flush 并落盘后原子替换。
库存和订单在同一份文件中保存，因此失败不会只扣库存而没有订单。
上一次完整快照保留为 `ascent-store.bin.bak`；损坏文件会报错，不会静默清空。

首次启动从原项目 UTF-8 文本 `product.db`、`user.db` 导入；这两个文件虽以 .db 结尾，实际是逗号分隔文本。
导入完成标记会持久化，清空商品后重启也不会重复导入。
密码仍保存 PBKDF2 哈希和随机盐，不保存明文。

`data/`（含个人运行数据和备份）、`target/` 不提交到 Git，也不应作为课程源码一起打包。
旧版数据不会被新程序读取；若发现旧数据且新文件不存在，服务端提示先迁移，防止丢失已有账号和库存。

## 已完成的功能

- 注册、登录、用户与管理员权限。
- 商品分类查询、名称/CAS/分子式搜索与指定字段过滤、详情、管理员新增/修改/删除。
- 下单数量校验、重复商品合并、服务端重新计算价格、库存不足整单回滚。
- 并发库存竞争防超卖，保存失败不发布修改。
- 本人订单查询，保留下单名称和单价快照。
- 管理员查看订单与登记发货、用户确认收货、运单信息和订单状态历史。
- 已完成订单商品评价、1–5 星评分、管理员回复、平均分/星级分布与分页查询。
- 按用户保存购物车、绝对数量设置、原子增减、移除、清空和整车结算；失败保留原购物车。
- 整单售后申请、管理员批准/拒绝、状态追踪、金额快照；退款批准与恢复库存原子保存，重复审核不重复恢复。
- 客服工单创建、关联本人订单、用户/管理员回复和关闭，保存完整对话。
- 两种协议共用业务层；新接口已接入两种帧格式，旧接口继续兼容。
- 按商品设置库存预警阈值，查询缺货和低库存商品，购买/退款后实时刷新。
- 管理员按日期统计订单、退款、净订单金额及净销量排行；只读快照保证查询口径一致。
- 可执行后端 jar，不需要额外安装任何数据库。

## 前端与交付状态

2026-12-09 本机已追加 40 条有来源的演示商品，当前共 51 条；价格、库存为演示值。
[演示数据说明、可重复导入与来源](docs/demo/README.md)；[商家新增商品表单样例（未预先导入）](docs/demo/商家新增商品表单样例.txt)。

2026-12-09 已同步 `deliverable/frontend-v2@2363a63`，包含购物车、订单详情、售后、评价、客服及管理端页面。
在该前端版本上仅补充后端、共享协议、测试和文档，没有额外修改前端 UI 或控制器。
新增 107 字段搜索与 214 增量加购已可调用；当前前端仍使用本地字段过滤和 210 + 211 加购，后续切换方式见协议 2.4 文档。
退款为课程演示的状态与库存记账，不进行真实资金支付；客服采用异步工单。
Maven 已编译当前 `ui/client` 与后端，旧 `bean/util` 仍排除。运行客户端可用 `start-client.bat`，或
`java -cp target/ascent-server-1.0.0-SNAPSHOT-all.jar com.ascent.ui.Ascentsys`。
运行前端 v2 时连接本服务，不要同时启动占用同一端口的 MockServer。

接口和兼容规则：[API 说明](docs/api-w2.md)。
新增 13 个操作及 DTO、状态流转、联调说明：[购物车/售后退款/客服接口](docs/api-business.md)。
高优先级功能、状态及联调说明：[发货收货、评价、库存预警与统计](docs/api-priority.md)。
按前端新增需求补充的接口：[字段搜索与原子增减购物车（2.4）](docs/api-frontend-2.4.md)。
文件存储设计、备份和验收：[文件版后端说明](docs/backend-file-store.md)。

最新后端协议为 2.4，新增接口与 DTO 见上述文档；[2026-12-09 验证记录](docs/verification-20261209.txt)。

项目总结报告：[2026-12-07 Word 报告（同步本次前端前的版本）](docs/AscentSys项目总结报告.docx)；[2026-12-07 验收记录](docs/verification-20261207.txt)。
