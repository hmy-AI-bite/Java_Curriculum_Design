# AscentSys 药品销售管理系统（Java 课程设计）

当前后端已完成 W2：Java 11 + Socket + SQLite，支持认证、商品查询与管理、事务下单及本人订单查询。
前端 UI 未修改，也未合并独立的 `deliverable/frontend-v2` 分支；后端已经兼容该分支的 v2 协议。

## 构建和运行

```bash
mvn test
mvn package
java -jar target/ascent-server-1.0.0-SNAPSHOT-all.jar
```

在项目根目录启动。服务端只监听 `127.0.0.1:5150`。
终端等待连接是正常状态：这是供 Swing 客户端使用的 Java Socket 服务，浏览器无法打开网页。
`*-all.jar` 包含 SQLite 等运行依赖；不带 `-all` 的 jar 是普通 jar。
也可以在 IDE 里运行 `com.ascent.server.ServerMain`。

启动会自动建表、兼容升级 W1 数据库、导入旧 UTF-8 文本数据（对应表为空时）、确保管理员存在。
数据保存在 `data/ascent.db`，不会提交到 Git。

- 演示管理员：`admin / admin123`（仅当 admin 不存在时创建；已有账号不会被覆盖）。
- 旧数据示例用户：`user1 / 1`。新注册用户仍要求 6–64 位密码。
- `src/resources/app.properties` 配置端口、数据库和旧数据路径；修改后需重新打包。

本机未配置 mvn 时可使用 IntelliJ 自带 Maven：

```powershell
& 'D:/IDEA/IntelliJ IDEA 2026.2.3/plugins/maven-plugin/lib/maven3/bin/mvn.cmd' '-Dmaven.repo.local=I:/AscentSys/.m2/repository' package
```

## 已完成

- Maven Java 11 / UTF-8 构建、可执行服务端 fat jar。
- SQLite 四张表、外键约束、索引及可重复的 W1 表结构升级。
- 旧文本数据迁移、价格存分、规格与初始库存分别保存。
- PBKDF2 + 随机盐；登录、注册、默认管理员。
- 商品列表、分类过滤、名称/CAS/分子式搜索、详情。
- 管理员商品新增、更新、删除；禁止删除已被订单引用的商品。
- 下单时从数据库读取名称和单价，合并重复商品，校验正数量及金额溢出。
- 同一事务扣库存、写订单及明细，失败整单回滚，支持并发库存竞争。
- 本人订单查询、下单名称和单价快照。
- 两种协议共用同一业务层：主线 Request/Response，以及前端 v2 的 int + Result/token。
- JUnit 覆盖认证、商品、事务回滚、并发、权限、数据库升级和真实 Socket 通信。

## 目录

```text
src/com/ascent/common/    主线协议、DTO、数字错误码
src/com/ascent/shared/    原样引入的前端 v2 共享契约
src/com/ascent/server/    启动、双协议分发、连接会话、token 会话
src/com/ascent/service/   AuthService / ProductService / OrderService
src/com/ascent/dao/       UserDao / ProductDao / OrderDao
src/com/ascent/db/        SQLite 连接、表结构升级、旧数据迁移
src/com/ascent/ui/        旧 Swing 界面（本次未修改，不参与 Maven 构建）
src/com/ascent/bean/      旧实体（保留）
src/com/ascent/util/      旧客户端通信和购物车（保留）
test/com/ascent/          真实 SQLite 与 Socket 测试
```

## 前后端联调

- 主线旧 Swing 客户端仍使用更早的裸数据协议，不能直接连接现在的服务端。
- 独立分支 `deliverable/frontend-v2`（参考提交 `4512171`）已实现新客户端；本次仅引入其 `shared` 包，没有合入 UI、客户端控制器或 MockServer。
- 新前端运行真实后端时应连接 `ServerMain`，不要同时启动占用同一端口的 MockServer。
- 前端 v2 的共享类、操作码及序列化版本保持原样，不需要为了本次后端修改 UI。
- 接口参数、鉴权、错误码映射和兼容差异见 [W2 接口说明](docs/api-w2.md)。

## 后续工作

- 与前端同学合并既有前端分支并完成界面演示，调整客户端构建与启动脚本。
- 按实际选择扩展订单状态等功能，准备 PPT 与每人的答辩内容。
- 当前 fat jar 入口为后端，不包含可运行的 Swing 界面；统一 server/client Launcher 留待整合阶段。

详细实现与验收说明：[W2 后端说明](docs/backend-w2.md)。
[W1 后端说明](docs/backend-w1.md)保留为历史记录，当前状态以 W2 为准。
