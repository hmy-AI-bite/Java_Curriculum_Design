# W2 后端实现与验收

本次仅实现后端和共享契约，不修改 `ui/bean/util`，不合并前端分支。
协议变更、参数及错误码详见 [W2 接口说明](api-w2.md)。W1 文档作为历史记录保留。

## 实现

```text
ServerMain
  → SocketServer（监听、最多 64 个长连接、停服关闭活动 Socket）
    → ClientHandler（识别 Request 对象帧 / v2 int 帧）
      → RequestDispatcher + ClientSession（连接身份）
      → V2Dispatcher + TokenSessions（跨连接 token）
          → AuthService / ProductService / OrderService
              → UserDao / ProductDao / OrderDao
                  → SQLite
```

ProductService 校验名称、价格、库存和主键。查询使用参数化 SQL；关键词通过 instr 按普通子串匹配，
因此 `%` 和 `_` 不会意外变成通配符。管理员权限在两个服务端分发器中校验。
商品保存及保存响应读取使用同一事务，确保旧接口更新时保留的规格也正确返回。

OrderService 校验空订单、数量及重复商品合并时的 int 溢出，订单用户来自服务端身份。
OrderDao 将跨表操作放在同一连接内，执行：

```text
BEGIN IMMEDIATE
→ 读取库中名称、价格、库存
→ 精确计算 long 分金额（乘法、累加均检查溢出）
→ UPDATE stock=stock-quantity WHERE id=? AND stock>=quantity
→ INSERT orders
→ INSERT order_items（数量、名称快照、单价快照）
→ COMMIT；异常则 ROLLBACK
```

这里显式执行 SQLite 的 BEGIN IMMEDIATE / COMMIT / ROLLBACK，不再额外调用 setAutoCommit(false)，
避免嵌套事务。每次 DAO 操作独立打开连接，启用外键和 5000ms busy_timeout。
先取得写锁可以避免并发下 DEFERRED 读事务升级写锁失败；条件扣库存防止超卖。

已被订单引用的商品不能物理删除；管理员可将库存改为 0。
本阶段不实现取消订单、支付、物流状态流转。

## 数据库升级

- 新库按 `db/schema.sql` 建四张表。
- 旧库启动时检查列：补 products.spec、order_items.product_name，不删除表或重置主键。
- 初次迁移时旧商品第六列同时保留为 spec，并按原规则解析初始 stock。
- 逗号解析保留空字段，允许 CAS/图片/分子式等可选值为空；无效用户行只报告行号，禁止输出密码。
- 历史空商品名称快照只能用升级时名称补齐；已保存的快照不会在下次启动时被覆盖。
- 已迁移 W1 库的规格此前未保存，升级后暂为空，可由管理员补充；不会根据当前库存伪造规格。
- 两种协议继续共用同一数据库；v2 适配层负责元/分和 authority/role 转换。

## 构建与运行

```bash
mvn test
mvn package
java -jar target/ascent-server-1.0.0-SNAPSHOT-all.jar
```

服务监听 127.0.0.1:5150，配置仍来自 classpath:/app.properties。
Maven Shade 保留 JDBC ServiceLoader 配置并设置 Main-Class，all jar 包含运行依赖。
fat jar 仅启动真实后端，不启动 MockServer 或 Swing UI。运行目录应为项目根目录，
以便读取旧文本；数据库位于相对运行目录的 data/ascent.db。

前端分支若要合入，应由整合阶段处理客户端源码和启动脚本；本次仅复用原样的 shared 契约。

## 验收覆盖

- 原 W1 密码、登录注册、UTF-8 迁移测试保留。
- 商品筛选、组合搜索、SQL/通配符文本、更新删除、无效参数与不存在 ID。
- 下单持久化、按服务端单价计费、重复商品合并、历史名称/单价快照。
- 多商品库存不足或商品不存在时整单回滚。
- 明细插入失败后库存、订单头、明细全部回滚。
- 数量和金额溢出拒绝，两个数据库连接竞争最后一件库存。
- 订单按本人过滤、非管理员写操作拒绝、注册不自动登录、失败重登录清除旧身份。
- v2 注册重名、失效 token、元/分转换、规格保存、空购物车和畸形参数。
- token 两小时边界过期及滑动续期。
- W1 旧库兼容升级、重复启动保留已有数据和快照。
- 真实 loopback Socket：common 登录购买、v2 token 跨连接购买、错误后连接继续使用及未知帧断开。
- 使用生产 SocketServer 验证 12 个长连接、握手超时、HTTP 误连后继续服务、停服关闭活动连接。
- 旧接口商品更新的规格响应、空可选商品列、用户迁移异常脱敏与回滚。

自动测试使用临时 SQLite 和临时监听端口，不接触正式 data/ascent.db。
受限沙箱可能禁止 loopback connect，此时 Socket 测试需要允许本机连接后运行，不能将其跳过后声称通过。

2026-11-23 自查后验证：`mvn test` 的 50 项测试通过，0 失败、0 错误、0 跳过；随后重新打包服务端。
另从前端分支取原样的 SocketConnection、认证/商品/订单控制器及其接口，在 target 下临时编译，
连接 `java -jar ...-all.jar` 启动的真实服务，跑通注册、登录、分类/商品/搜索、伪造低价下单、
本人订单查询和库存刷新。确认 SQLite 写入一张订单和一条明细。测试数据库隔离在 target 下；
上述临时客户端源码未作为项目变更交付，也没有改动前端 UI。

## 自查修复记录

1. 原固定八线程处理永久长连接，第九个连接可能在对象流握手阶段等待到客户端超时。
   改为有上限的直接分派连接线程，禁止无限排队；加入握手/空闲超时与停服关闭全部活动 Socket。
2. 旧商品更新请求不带 spec，数据库保留规格但响应回显 null。改为同一保存事务内读取真实结果。
3. StringTokenizer 会丢弃连续逗号间的空值。改用保留空字段的列解析，并保持必填字段校验。
4. 用户迁移列数错误异常包含整行密码。改为仅报告文件与行号，不输出原始用户行。
5. HTTP GET 误连原本打印对象流异常堆栈。现在明确提示使用 Swing v2 客户端，合法 API 不变。

Service 业务边界、DAO 保存/回滚、token 同步与续期、协议分帧和连接生命周期均有中文说明。
