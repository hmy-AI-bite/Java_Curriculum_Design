# 高优先级功能接口与验收

更新：2026-12-04。当前协议为 **2.3**，继续使用纯 Java 文件存储，前端 UI 未修改。
2.2 增加发货收货与评价，2.3 增加库存预警与统计；兼容原有接口。

## 发货收货与评价：协议 2.2

原 2.0/2.1 帧、操作码、DTO 构造器和 serialVersionUID=1 保留，追加以下接口。
下表 DTO 均位于 `com.ascent.common.dto`，包括 v2 的新增返回数据；金额字段为 long 分。
既有 v2 的 200/201/213 仍返回原 shared.dto.OrderDto，金额为 BigDecimal 元。

| 常量名 | common op | v2 op | 业务参数 | 返回值 | 权限 |
|---|---:|---:|---|---|---|
| CONFIRM_RECEIPT | 22 | 202 | Integer/Long orderId | OrderDetailDTO | 订单本人 |
| GET_ORDER_DETAIL | 23 | 203 | Integer/Long orderId | OrderDetailDTO | 本人或管理员 |
| ADMIN_LIST_ORDERS | 32 | 303 | 无 | List&lt;OrderDTO&gt; | 管理员 |
| ADMIN_SHIP_ORDER | 33 | 304 | ShipOrderRequest | OrderDetailDTO | 管理员 |
| SAVE_REVIEW | 70 | 240 | ReviewRequest | ReviewDTO | 已完成订单本人 |
| GET_PRODUCT_REVIEWS | 71 | 106 | ReviewQuery | ReviewPageDTO | 公开 |
| LIST_MY_REVIEWS | 72 | 241 | 无 | List&lt;ReviewDTO&gt; | 本人 |
| ADMIN_REPLY_REVIEW | 73 | 330 | ReviewReplyRequest | ReviewDTO | 管理员 |

common 发送 `Request(op, payload)`，无业务参数传 null，身份绑定当前 Socket。
v2 登录接口仍是 102；需登录操作发送 `int op`、`String token`，有业务参数再发送一个对象。
**公开 106 只发送 int op、ReviewQuery，不发送 token。** 无业务参数的操作只发 token，不额外发 null。
响应仍分别为 Response 和 Result；错误先检查 isOk()，再使用 data。

### DTO 字段与构造参数

以下按构造器参数顺序列出，访问方法为 getXxx()；refunded 使用 isRefunded()。

| 类型 | 字段 |
|---|---|
| ShipOrderRequest | long orderId, String carrier, String trackingNumber |
| FulfillmentDTO | long orderId, String carrier/trackingNumber/shippedAt/receivedAt |
| OrderEventDTO | String fromStatus/toStatus, long actorId, String createdAt/note |
| OrderDetailDTO | OrderDTO order, FulfillmentDTO fulfillment, List&lt;OrderEventDTO&gt; events |
| ReviewRequest | long orderId/productId, int rating, String content |
| ReviewReplyRequest | long reviewId, String reply |
| ReviewQuery | long productId, int rating/page/pageSize |
| ReviewDTO | long id/orderId/productId/userId, int rating, String content/createdAt/updatedAt/adminReply, long replyBy, String repliedAt |
| ProductReviewDTO | long id/productId, String authorName, int rating, String content/adminReply/createdAt/updatedAt/repliedAt, boolean refunded |
| ReviewPageDTO | long productId/reviewCount, BigDecimal averageRating, Map&lt;Integer,Long&gt; ratingCounts, long matchedCount, int page/pageSize, List&lt;ProductReviewDTO&gt; rows |

集合为防御复制的只读集合。时间统一为 `yyyy-MM-dd HH:mm:ss`，旧 v2 OrderDto.createdAt 保持 ISO 格式。
未发货时 fulfillment=null；未收货时 receivedAt=null；新评价尚未回复时 adminReply/repliedAt=null、replyBy=0。

### 订单与售后规则变化

```text
CREATED → 管理员发货 → SHIPPED → 本人确认收货 → COMPLETED
    └──────────────────┴──────────────────────┘
                申请售后 → REFUND_PENDING
                           ├→ 批准 → REFUNDED
                           └→ 拒绝 → 恢复申请前状态
```

- 发货填写承运方 1–40 字、运单号 1–80 字；只能从 CREATED 发货，不重复扣库存。
- 只能由订单本人确认已发货订单；重复发货、重复收货及售后中的发货/收货都返回业务错误。
- 运单、状态及状态历史一起提交，写盘失败全部回滚。此处是课程演示发货登记，不连接外部物流。
- 退款现在接受 CREATED、SHIPPED、COMPLETED；原 50/220、53/311 的参数结构和编号保留。
- RefundDTO 追加 previousOrderStatus/getPreviousOrderStatus()，原构造器仍可用，旧文件缺少该字段时默认 CREATED。
- 审核拒绝恢复申请前状态；批准仍按原订单数量恢复库存。收货后退款不抹去运单、评价及历史。
- 新订单记录创建事件，后续发货、收货和售后状态变化追加事件。旧订单不会伪造过去的操作记录，首次读取历史可为空。

### 评价规则与公开信息

- 只允许本人 COMPLETED 订单包含的商品评价，评分为 1–5 的整数，内容 1–500 字。
- 同一订单同一商品只有一条评价；再次保存修改原记录，保留评价 ID 和创建时间，重新购买可另评。
- 管理员仅能回复评价，回复 1–500 字，不修改用户内容和评分；用户改评保留管理员回复。
- 售后待审核或退款后不能新增、修改评价；已有评价保留，公开列表在退款后标记 refunded=true。
- 公开 ProductReviewDTO 只显示账号首个 Unicode 字符加 `***`，不包含用户 ID、订单 ID 和完整登录名。
- 私有 ReviewDTO 仅返回本人或回复操作的管理员，不作为公开列表输出。
- ReviewQuery.rating=0 为全部，1–5 筛选对应评分；page 从 1 开始，pageSize 为 1–50，超出末页返回空列表。
- 列表按评价 ID 倒序。reviewCount、平均分和 1–5 星分布始终覆盖该商品全部评价；matchedCount、rows 服从筛选。
- 平均分使用 BigDecimal 四舍五入保留两位，无评价返回 0.00，不接受客户端直接修改平均分。

### 错误与兼容

沿用数字错误码：1002 无权限，1003 参数/状态冲突，1004 不存在或不属于本人，5000 文件失败。
v2 分别为 UNAUTHENTICATED/PERMISSION_DENIED、VALIDATION_ERROR、NOT_FOUND、DB_ERROR。
评价查询对象类型错误只影响当前请求，后续已知帧仍可继续。

前端需同步 common DTO、操作码、shared.Protocol，并支持 OrderDto.status 新值 SHIPPED/COMPLETED；
旧字段和 serialVersionUID 保持。只同步后端不会自动新增前端按钮或页面。

## 验收记录

测试均使用临时文件和本机临时端口，不修改正式 `data/`。
覆盖购买资格、用户隔离、状态与事件一致性、售后拒绝恢复原状态、重复操作、公开信息裁剪、
评分计算、分页边界、并发改评不重复、写盘失败回滚、重启及旧文件兼容，并通过真实 Socket 跨协议联调。

第一阶段执行 `mvn test package`：95 项测试通过，0 失败、0 错误、0 跳过，可执行 jar 打包成功。

## 库存预警与统计：协议 2.3

以下接口均为管理员权限，在服务端再次核验文件中的角色。DTO 位于 `common.dto`，金额为 long 分。

| 常量名 | common op | v2 op | 业务参数 | 返回值 |
|---|---:|---:|---|---|
| ADMIN_SET_STOCK_THRESHOLD | 80 | 340 | StockThresholdRequest | StockAlertDTO |
| ADMIN_LIST_STOCK_ALERTS | 81 | 341 | 无 | List&lt;StockAlertDTO&gt; |
| ADMIN_GET_STOCK_STATUS | 82 | 342 | Integer/Long productId | StockAlertDTO |
| ADMIN_GET_STATISTICS | 90 | 350 | StatisticsQuery 或 null | StatisticsDTO |

v2 340/342/350 发送 `int op`、token、业务参数三个值；341 只发 op 和 token。
**350 使用默认查询时仍须显式 writeObject(null)，不能省略第二个对象参数。** common 无业务参数时传 null。

| DTO | 字段及构造顺序 |
|---|---|
| StockThresholdRequest | long productId, int threshold |
| StockAlertDTO | ProductDTO product, int threshold, String level |
| StatisticsQuery | String fromDate/toDate, int topLimit |
| ProductSalesDTO | long productId, String productName, long orderedQuantity/orderAmountCents/refundedQuantity/refundAmountCents/netQuantity/netAmountCents |
| StatisticsDTO | String fromDate/toDate, long orderCount/orderAmountCents/refundedOrderCount/refundAmountCents/netOrderAmountCents/orderedQuantity/netQuantity/userCount/productCount/lowStockCount, Map&lt;String,Long&gt; statusCounts, List&lt;ProductSalesDTO&gt; topProducts |

所有字段使用 getXxx()；集合为只读副本。

### 库存规则

- 未设置过阈值的商品默认 threshold=10，包括从旧文件读取的商品；阈值允许 0，不允许负数。
- stock=0 为 OUT_OF_STOCK；stock>0 且 stock<=threshold 为 LOW_STOCK；其余为 NORMAL。
- 设置阈值不修改库存。340、342 可返回 NORMAL 商品；341 只返回缺货/低库存商品，按库存升序、商品 ID 升序排列。
- 告警从同一份当前快照计算，不保存额外的告警状态；下单扣库存、退款恢复库存后查询会立即反映变化。
- 商品删除时同一事务清理其阈值，重新新增商品不会继承被删除商品的设置；历史订单引用的商品仍不允许删除。
- 阈值写盘失败时原设置和库存不变。

### 统计口径

- null 查询默认全部日期、前 10 名；fromDate/toDate 为有效 `yyyy-MM-dd`，null/空白为不限制，起止日均包含。
- 起始日不能晚于结束日；topLimit 允许 1–50。无订单返回零值和空排行，状态数量固定包含五种订单状态。
- **按订单创建日期选择订单群组**，统计其当前状态；不是按退款审核发生日期汇总的退款流水。
- orderCount/orderAmountCents/orderedQuantity 包含选中群组的所有订单；只有当前 REFUNDED 的已批准整单退款才计入 refundedOrderCount/refundAmountCents 和退款商品数量。
- 待审核、已拒绝申请不扣减。即使批准发生在查询日期范围外，只要原订单在群组内，该笔退款仍冲减原订单。
- netOrderAmountCents=orderAmountCents-refundAmountCents；netQuantity=orderedQuantity-已退款商品数量。
- 商品排行同时给出下单、退款和净数量/净金额；按净数量降序、净金额降序、商品 ID 升序排列，topLimit 只裁剪排行，不改变总计。
- 数量和金额取订单明细快照，管理员后来改价不改历史统计；商品展示名称取当前商品名称。
- **userCount、productCount、lowStockCount 为当前全局账号数、商品数、低库存商品数，不受订单日期范围影响**，账号数包含管理员。
- 汇总在一次只读文件快照内完成，不修改主文件或备份。金额溢出返回 VALIDATION_ERROR/1003，不返回截断或错误总额。
- 本项目没有真实支付结算，这些是课程订单记账数据，前端应标注“订单金额/净订单金额”，不要标为已到账营业收入。

参数、权限、未找到和文件失败错误码沿用上述 2.2 约定。

### 第二阶段验收

执行 `mvn test package`：**112 项测试通过，0 失败、0 错误、0 跳过**，可执行 jar 打包成功。
其中原 79 项继续通过，第一阶段新增 16 项，第二阶段新增 17 项。

第二阶段覆盖默认/自定义阈值、缺货边界、阈值持久化、删除清理、下单/退款后的实时告警、写盘失败回滚；
统计空数据、只读行为、快照价格、日期边界、退款群组归属、待审核/拒绝处理、排行与总计、权限及溢出。
真实 Socket 验证跨协议设置阈值、购买触发告警、退款清除告警和统计冲减，并验证类型错误后下一帧可继续。
运行包检查无 SQL 脚本、JDBC 引用或数据库驱动。
