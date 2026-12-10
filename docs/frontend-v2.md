# 前端 v2 交付说明

> 分支：`deliverable/frontend-v2`
> 当前基线：`main` @ `6521c95`（后端协议 2.3 + Java 文件存储），合并提交 `e61c2f5`
> 历史基线：`7b2b35b`（队友 W1 后端）
> 作者：前端（成员 A）
> 用途：评审并交付客户端 v2；**已与 main 合并，可直接连正式后端运行**。

---

## 一、当前状态（2026-12-07 合并后）

| 项 | 状态 |
|---|---|
| 与 `main` 合并 | 已完成，`main` 的 6 个后端提交全部并入 |
| 冲突 | 5 个，全在 `com.ascent.shared`，已取 `main` 版本（向后兼容超集） |
| 客户端代码 | 合并时**一行未改**即可编译、连正式后端；本轮又补了购物车与订单状态入口 |
| 编译 | 106 个源文件，0 错误（`--release 11`） |
| 联调 | 已连 `ServerMain` 跑通登录、分类、商品、服务端购物车（210–213）、下单、订单详情（203）、确认收货（202） |

后端这期间的变化（详见 main 的 README 与 `docs/backend-file-store.md`）：

- **不再使用 SQL/JDBC**，改为 `data/ascent-store.bin` 整份快照 + 锁 + 原子替换 + `.bak`；
- 协议从 2.0 升到 **2.3**，原有 100–105 / 200 / 201 / 300–302 全部保留，只做增量；
- 新增购物车、售后退款、客服工单、发货收货、评价、库存预警、统计；
- 112 项 JUnit 全绿，打包 jar 已完成冒烟。

---

## 二、三分钟跑起来（正式后端）

需要 Maven（本机可用 IDEA 自带的）：

```powershell
cd <仓库根目录>
mvn clean package
java -jar target/ascent-server-1.0.0-SNAPSHOT-all.jar
```

另开一个终端启动客户端：

```powershell
java -Dfile.encoding=UTF-8 -cp bin com.ascent.ui.Ascentsys
```

没有 Maven 时也可以直接编译：

```powershell
javac -encoding UTF-8 --release 11 -d bin (Get-ChildItem -Recurse src -Filter *.java | ForEach-Object FullName)
New-Item -ItemType Directory -Force bin\images | Out-Null
Copy-Item src\images\* bin\images -Force
Copy-Item src\resources\app.properties bin\app.properties -Force
```

账号：`user1 / 1`，管理员 `admin / admin123`。

期望看到：登录窗口 → 主界面 11 个商品 → 搜索、详情、加购、下单、订单回执。

![主界面](screenshots/main.png)

> 截图是连**正式后端**拍的：产品 1 库存 278，是本次联调下单扣了 2 件之后的值。

`start-all.bat` 直接启动**正式后端**（`com.ascent.server.ServerMain`），不再使用 MockServer；
第一次运行前先双击 `build.bat` 编译出 `bin\`，之后每次改代码也重新跑一次 `build.bat`。
也可以分开启动：`start-server.bat` 起服务端，`start-client.bat` 起客户端。

---

## 三、联调结果（2026-12-07 实测）

| 项目 | 结果 |
|---|---|
| 全量编译（102 个文件） | 0 错误 |
| 正式服务端登录 `user1/1` | 通过，返回 token |
| 分类查询 | 4 个分类 |
| 商品查询 | 11 个商品，金额与库存正确 |
| 下单（2 × 产品1，单价 1100.00） | 订单号 `20261207220243-1`，总额 `2200.00`，状态 `CREATED` |
| 我的订单 | 返回 1 单 |
| 客户端界面 | 表格、右侧预览、结构图、状态栏均正常 |

服务端与客户端两端都调用了 `ObjectOutputStream.reset()`，
所以「同一个 DTO 二次下发只写引用」的坑不会再导致刷新后库存不变。

---

## 四、这次合并具体做了什么

1. `git merge origin/main`，5 个 add/add 冲突：

   ```
   src/com/ascent/shared/Protocol.java
   src/com/ascent/shared/ErrorCode.java
   src/com/ascent/shared/dto/ProductDto.java
   src/com/ascent/shared/dto/CartItemDto.java
   src/com/ascent/shared/dto/OrderDto.java
   ```

   全部取 `main` 版本：`Protocol` 是他们扩展的 2.3 操作码全集，
   `OrderDto` 多了 `status`，`ErrorCode` 多了 `NOT_FOUND`，其余是注释差异。

2. `Result`、`ApiException`、`LoginResult`、`OrderLineDto`、`UserDto` 自动合并，无冲突。

3. 后端代码（`common/dao/service/server/store`、`pom.xml`、`test/`）保持 main 原样，未做任何改动。

---

## 五、客户端结构（保持不变）

```
Swing 窗口（ui）
   ↓ 只认接口，不认 socket
控制器接口（client.AuthController / ProductController / OrderController）
   ↓ 实现
SocketAuthController 等 → SocketConnection（一个连接，同步请求-响应）
   ↓
服务端（ServerMain，协议 2.3）
```

几条硬约定：

- **窗口里不允许出现 `new Socket(...)` 或直接发操作码**，全部走控制器；
- 控制器方法**都是阻塞的**，调用方必须放进 `AsyncRunner`（`SwingWorker`），保证 EDT 不被卡住；
- 登录态（token、当前用户）放在 `Session` 里，由 `MainFrame` 持有并向子窗口传递；购物车改为**服务端存储**，由 `CartController` 读写，本地不再缓存；
- 业务失败（`Result.fail`）抛 `ApiException`，**不断连接**；IO 失败才断开，下次调用自动重连。

---

## 六、已接入的后端能力与下一步

本轮已把后端 2.x 的业务接口基本接进客户端（只改 `client`/`ui`，**未动后端**）：

| 功能 | 协议操作码 | 前端位置 |
|---|---|---|
| 服务端购物车（加购 / 改数量 / 清空 / 结算） | 210 / 211 / 212 / 213 | `client/CartController`、`client/SocketCartController`、`ui/ShoppingCartDialog` |
| 订单状态（我的订单 / 详情 / 确认收货） | 202 / 203 | `ui/OrderHistoryDialog`、`ui/OrderDetailDialog`、`MainFrame`「我的订单」菜单 |
| 售后退款（申请 / 我的记录 / 审核） | 220 / 221 / 310 / 311 | `client/SupportController`、`ui/RefundDialog`、`OrderDetailDialog`「申请售后」、`AdminDialog`「售后审核」 |
| 商品评价（查看 / 提交） | 106 / 240 | `client/ReviewController`、`ui/ReviewDialog`、`ProductDetailsDialog`「查看评价」、`OrderDetailDialog`「评价商品」 |
| 客服工单（新建 / 回复 / 关闭 / 处理） | 230–233 / 320 | `ui/TicketDialog`（我的工单）、`AdminDialog`「工单处理」 |
| 管理端商品 CRUD | 300 / 301 / 302 | `AdminDialog`「商品管理」 |
| 订单发货 | 304 | `AdminDialog`「订单发货」 |
| 库存预警 / 经营统计 | 340–342 / 350 | `AdminDialog`「库存预警」「经营统计」 |

行为说明：

- 数量改动立即写服务端（`0` 表示移除），结算走后端事务（扣库存 + 建单 + 清空购物车）；
- 订单页只对「已发货」的订单开放「确认收货」，成功后状态变 `COMPLETED`，并写入状态历史（详情页可见）；
- 主界面状态栏的件数来自服务端购物车，登录后自动刷新；
- 管理后台（`Ctrl+M`）只对 `admin` 账号可见，六个页签：商品管理、订单发货、库存预警、经营统计、售后审核、工单处理；
- 评价只能对「已完成」订单提交，商品详情页可以只看评价。

联调证据：`docs/screenshots/cart-v2.png`（服务端购物车）、`orders-v2.png`（我的订单）、`review.png`（商品评价）、`ticket.png`（工单对话）、`review-filter.png`（评价筛选）、`admin.png` / `admin-orders.png` / `admin-stock.png` / `admin-stats.png` / `admin-review.png`（管理后台各页签）。

本次补齐的四项：

| 功能 | 协议操作码 | 实现位置 |
|---|---|---|
| 管理员回复评价 | 330 | 管理后台「评价管理」页签：按商品 ID 查询、选中后回复（`AdminDialog.replyReview`） |
| 评价分页 + 按星级筛选 | 106 | `ReviewDialog` 顶部增加「星级」下拉与「上一页/下一页」，每页 10 条，标题显示匹配总数 |
| 断线自动重试登录 | 200 | `SocketConnection` 遇到 IO 故障或 `UNAUTHENTICATED` 时调用续期钩子，登录成功后用新 token 重试一次；`MainFrame` 注册钩子，`Session` 在内存里保存账号密码（不落盘） |
| 客户端纳入 Maven 编译 | — | `pom.xml` 去掉 `ui` 的 exclude，并把 `src/images` 打成资源 |

断线续期的验证：`_check/ReloginProbe` 用过期 token 调购物车接口，客户端自动重新登录后请求成功（token 由 `4970c742` 换成 `cf97a978`）。

另外：

- [ ] 本机没有 Maven（`mvn` 与本地仓库都不存在），`mvn` 编译/打包未在本机验证，只用 `javac -encoding UTF-8 --release 11` 全量编译通过；
- [ ] `docs/client-v2-protocol.md` 里「数据源换 SQLite」的表述已过时，按文件存储更新。

---

### 本轮新增（2026-12-08）：搜索范围、排序与按数量加购

- 主界面新增「搜索范围」下拉（全部字段 / 名称 / CAS 号 / 分子式）与「排序」下拉（默认顺序、价格升降序、库存升降序、规格升降序）：商品一次拉全量后在前端过滤、排序，切换分类/关键字/排序都保持当前选中行（`ui/ProductPanel.java`）。
- 详情页新增「数量」输入（1 ~ 当前库存），加入购物车按「现存 + N」写服务端；协议 2.3 没有增量加购码，所以是「先 `210` 查、再 `211` 覆盖」（`client/SocketCartController.addQuantity`）。
- 两项都不依赖后端改动；如果要让语义更准确，给后端的两个可选提案写在 [`backend-handoff.md`](backend-handoff.md)：`107 SEARCH_PRODUCTS_V2`（搜索字段下推）与 `214 ADD_CART_ITEM`（原子加购），都只增不改、老客户端不受影响。
- 截图：`screenshots/main-sort.png`（排序 + 搜索范围）、`screenshots/details-qty.png`（数量输入）。
- 验证：`_check/FeatureProbe` 16/16 通过（默认 11 条、价格/库存/规格各升降序、分子式与 CAS 命中、清空恢复、加购 1+3=4）。

---

### 本轮新增（2026-12-08）：一档体验补齐

六项都只改前端，后端零改动：

| 能力 | 位置 | 说明 |
|---|---|---|
| 商品列表评分列 | `ui/ProductPanel.ProductTableModel` | 列表显示 `5.0(4)` 形式的平均分与条数；打开列表后异步逐个查 `106`，失败的商品显示 `—` |
| 详情页评分摘要 | `ui/ProductDetailsDialog.loadReviewSummary()` | 「查看评价」旁显示「共 N 条 · 平均 x.x 分」 |
| 新建工单选订单 | `ui/TicketDialog.createTicket()` | 「关联订单」改为下拉，来源 `orders.listMyOrders()`，无需再手填订单 ID |
| 工单状态筛选 | `ui/TicketDialog.statusFilter` | 顶部下拉：全部 / 处理中 / 已关闭，本地过滤 |
| 主界面待办徽标 | `ui/MainFrame.refreshPending()` | 状态栏追加「待收货 x · 待评价 y · 工单回复 z」，登录后、打开订单/工单/购物车后刷新 |
| 完善「关于」页 | `ui/MainFrame.AboutActionListener` | 补充协议版本、服务器地址、常用操作与演示账号 |

- 截图：`screenshots/main-pending.png`（评分列 + 状态栏待办）、`screenshots/tickets-v2.png`（工单状态筛选）、`screenshots/details-qty.png`（评分摘要 + 数量）。
- 验证：`_check/FeatureProbe` 16/16 仍通过；`_check/UiShot5` 截图时主窗口状态栏显示「待收货 0 · 待评价 3 · 工单回复 1」，与接口返回一致。

### 本轮新增（2026-12-09）：对接协议 2.4（107 字段搜索 / 214 原子加购）

后端 `main@545ce40` 已实现 107 与 214，本分支合并后让客户端真正用上：

| 协议 | 客户端落点 | 行为 |
|---|---|---|
| `107 SEARCH_PRODUCTS_V2` | `client/SocketProductController.searchByField()` + `ui/ProductPanel.doSearch()` | 搜索范围选「名称 / CAS 号 / 分子式」时走服务端；选「全部字段」或关键字为空仍在本地过滤。107 不带 token、不支持分类过滤，返回后仍在本地套分类/排序 |
| `214 ADD_CART_ITEM` | `client/SocketCartController.adjustDelta()` / `addQuantity()` | 详情页「买 N 件」和列表加购改为一次原子调用，不再「先查再 211 覆盖」；214 不幂等，走 `SocketConnection.callNoRenew()` 关闭自动续期重试 |

- **补齐了后端漏提交的两个类**：`shared/dto/ProductQuery.java`、`common/dto/CartDelta.java`。`main@545ce40` 引用它们但文件不在树里，`main` 编译不过（`找不到符号 CartDelta / ProductQuery`），本分支先补上；后端已在 `main@9b116a3` 补回同样内容，两分支合并后构建正常。
- 联调（`_check/CompatProbe`，对 `ServerMain` 真实跑）：107 的 name / cas / formula / 未知字段退回全部 四项 PASS；214 的 +2、-1、复位 三项 PASS，7/7 全过。
- 编译：`javac --release 11` 116 个源文件 0 错误。

---

## 七、相关分支

| 分支 | 说明 |
|---|---|
| `main` | 队友后端，协议 2.4（含 107 / 214），稳定基线 |
| `deliverable/frontend-v2` | **本分支**，客户端 v2 + 已合并 main（含补齐的两个协议 DTO） |
| `wip/client-v2-full` | 基于最初提交的完整可运行版，含旧服务端改造与更多文档；仅作开发留档，不用于合并 |

---

## 八、想撤销这个分支

```powershell
git branch -D deliverable/frontend-v2          # 删本地
git push origin --delete deliverable/frontend-v2   # 删远端
```

`main` 不受任何影响。
