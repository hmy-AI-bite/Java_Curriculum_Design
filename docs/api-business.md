# 购物车、售后退款与客服接口

更新：2026-12-04。后端扩展已完成，前端 UI 和控制器未修改。所有数据继续使用 Java 文件存储，不使用 SQL 或数据库驱动。

本文记录 2.1 业务接口。当前扩展为 2.4，发货收货、评价、库存统计和退款恢复原状态见 [高优先级功能](api-priority.md)，
新增 214/common 44 原子增减购物车见 [前端需求接口 2.4](api-frontend-2.4.md)。2026-12-09 已同步前端 v2 页面，下文 UI 未修改是 2.1 时的历史状态。

## 本次需要同步给前端的内容

- `shared.Protocol.VERSION` 更新为 2.1，追加 13 个操作，原 2.0 操作码和帧格式保留。
- `shared.dto.OrderDto` 追加 `status`、`getStatus()`、`setStatus()`，保留 serialVersionUID=1，旧客户端可忽略新字段。
- `shared.ErrorCode` 追加通用 `NOT_FOUND`，用于新业务资源不存在或不属于当前用户。原接口的商品未找到错误码不变。
- 新接口复用 `common.dto` 下的 DTO；前端需同步 `common/dto` 包和新版 `shared` 包，再增加控制器/界面入口。原有下单、列表功能无需改调用方式。
- **金额单位区别**：新接口中的 `CartLineDTO.product.priceCents`、`RefundDTO.amountCents` 是 long 分；v2 结算返回的 `OrderDto.totalAmount` 仍是 BigDecimal 元。

客服是用户与管理员的异步工单，支持持久化多轮消息，不包含实时聊天推送。退款是课程演示的整单退款记账和库存处理，不连接真实支付渠道；没有真实扣款、打款或退货物流。

## 请求与权限

保持 Java Socket 对象流，地址 `127.0.0.1:5150`。不是 HTTP/REST API。

- common：`writeObject(new Request(op, payload))`，响应 `Response`；在同一连接先登录，服务端从 ClientSession 获取用户。
- v2：先 `writeInt(op)`，再 `writeObject(token)`；有业务参数的操作再写一个对象。响应 `Result<T>`。
- 下表“业务参数”为空时，common 传 null；v2 只发送 token，不额外发送 null。
- 用户 ID、消息作者与管理员身份均从服务端会话取得，不能通过业务参数指定。
- 所有新增接口必须登录；管理操作由服务端文件中的角色再次校验。工单回复和关闭可由本人或管理员执行。
- 列表按记录 ID 倒序；本人列表仅返回本人数据，管理列表返回全部状态。

双方先创建 ObjectOutputStream 并 flush，再创建 ObjectInputStream。每次发送前 reset，写完 flush，同一连接串行收发。

## 接口表

DTO 未标包名时均为 `com.ascent.common.dto`；常量名在 common 中不带 OP_，在 shared.Protocol 中带 OP_。

| 功能/常量名 | common op | v2 op | 业务参数 | 返回数据 | 权限 |
|---|---:|---:|---|---|---|
| GET_CART | 40 | 210 | 无 | List&lt;CartLineDTO&gt; | 本人 |
| SET_CART_ITEM | 41 | 211 | OrderItemDTO(productId, quantity) | List&lt;CartLineDTO&gt; | 本人 |
| CLEAR_CART | 42 | 212 | 无 | Boolean.TRUE | 本人 |
| CHECKOUT_CART | 43 | 213 | 无 | common: OrderDTO；v2: shared.dto.OrderDto | 本人 |
| APPLY_REFUND | 50 | 220 | RefundRequest(orderId, reason) | RefundDTO | 本人订单 |
| LIST_REFUNDS | 51 | 221 | 无 | List&lt;RefundDTO&gt; | 本人 |
| ADMIN_LIST_REFUNDS | 52 | 310 | 无 | List&lt;RefundDTO&gt; | 管理员 |
| ADMIN_REVIEW_REFUND | 53 | 311 | RefundReviewRequest(refundId, approved, note) | RefundDTO | 管理员 |
| OPEN_TICKET | 60 | 230 | OpenTicketRequest(orderId, title, message) | TicketDTO | 本人 |
| LIST_TICKETS | 61 | 231 | 无 | List&lt;TicketDTO&gt; | 本人 |
| REPLY_TICKET | 62 | 232 | TicketReplyRequest(ticketId, message) | TicketDTO | 本人或管理员 |
| CLOSE_TICKET | 63 | 233 | Long 或 Integer ticketId | TicketDTO | 本人或管理员 |
| ADMIN_LIST_TICKETS | 64 | 320 | 无 | List&lt;TicketDTO&gt; | 管理员 |

响应对象仅在成功时使用 data，失败时先显示 message，不直接强转 data。

## DTO 字段

所有新增 DTO 均实现 Serializable、serialVersionUID=1，字段不可变，使用构造器赋值及 getter 访问。
时间字符串统一为 `yyyy-MM-dd HH:mm:ss`；既有 v2 OrderDto.createdAt 继续使用 ISO 本地时间。

| DTO | 字段及类型 |
|---|---|
| CartLineDTO | long productId, int quantity, ProductDTO product |
| RefundRequest | long orderId, String reason |
| RefundReviewRequest | long refundId, boolean approved, String note |
| RefundDTO | long id/orderId/userId/amountCents, String reason/status/reviewNote/createdAt/reviewedAt |
| OpenTicketRequest | long orderId, String title/message |
| TicketReplyRequest | long ticketId, String message |
| TicketMessageDTO | long authorId, boolean admin, String message/createdAt |
| TicketDTO | long id/userId/orderId, String title/status/createdAt, List&lt;TicketMessageDTO&gt; messages |

布尔字段使用 `isApproved()`、`isAdmin()`；其他字段使用 `getXxx()`。TicketDTO.messages 是防御复制的只读列表。
退款待审核时 reviewNote、reviewedAt 为 null。

## 业务规则与状态流转

购物车：

1. SET_CART_ITEM 设置商品的**绝对数量**，同一请求重试不会累计；quantity=0 移除，负数报错。不存在的商品不能新增。
2. 保存时核验当前库存，但不预占库存。列表中的商品展示值取当前商品；已删除商品 product=null，用户仍可移除该行。
3. 结算使用购物车全量内容，再次从文件核验库存、计算实时价格和名称快照；不信客户端传入的名称/单价。
4. 扣库存、创建订单、清空购物车在同一次文件事务中提交。缺货、商品下架、金额溢出或写盘失败时原购物车和库存保留。
5. 结算成功后重复结算会因空购物车失败。原 200 PLACE_ORDER 继续支持客户端传入商品列表，该旧接口不会读取或清空服务端购物车。新页面应使用 213，避免混用造成重复购买。

售后退款：

```text
订单 CREATED/SHIPPED/COMPLETED → 申请 → REFUND_PENDING → 批准 → REFUNDED
                                                  └→ 拒绝 → 申请前状态（允许重新申请）
退款记录               PENDING → APPROVED / REJECTED（终态）
```

- 只接受本人整单申请，原因 1–500 字；退款金额从原订单总额计算，商品改价不影响退款金额。
- 一个订单同时只能有一条待审核记录，退款后的订单不能再申请。
- 审核说明 1–500 字，批准和拒绝均需填写；只处理 PENDING，重复审核返回业务错误。
- 批准时退款记录、订单状态和所有商品库存一起保存；库存只加回原订单数量，商品当前价格、名称等保持最新值。
- 库存恢复发生整数溢出或文件写入失败时整笔审核回滚，申请仍待审核，库存不改变。
- 本课程版本没有支付状态，CREATED/SHIPPED/COMPLETED 均可申请售后；该流程不证明资金已实际支付或退回。

客服工单：

- orderId=0 表示一般咨询；大于零时必须是本人订单，可以关联正在售后或已退款的订单。
- 标题 1–80 字，消息 1–1000 字；先去首尾空格再校验，按 Java String.length() 计数。
- 创建时写入首条消息；后续回复追加消息快照，记录服务端验证的作者 ID、是否管理员及时间。
- 本人和管理员均可回复、关闭；关闭后状态 CLOSED，只能查看，重复关闭仍返回 CLOSED。
- 不提供用户指定其他用户 ID 查询、替他人关联订单或伪造客服身份的接口。

## 错误码与重试

| 场景 | common code | 新接口 v2 errorCode |
|---|---:|---|
| 未登录/token 无效 | 1002 | UNAUTHENTICATED |
| 无管理权限 | 1002 | PERMISSION_DENIED |
| 对象类型、数量或文本非法，空购物车，状态冲突，溢出 | 1003 | VALIDATION_ERROR |
| 资源不存在或不属于本人 | 1004 | NOT_FOUND |
| 库存不足 | 2001 | STOCK_NOT_ENOUGH |
| 文件读写失败 | 5000 | DB_ERROR（兼容旧命名） |

网络超时可能发生在写盘成功但响应未收到之后。购物车数量设置和关闭工单可重试；结算、退款申请、审核、工单创建和追加消息应先查询状态/历史，再决定是否重发，避免重复业务。

## v2 调用顺序示例

下面每一步均需检查 Result.isOk()，`call` 代表按上述对象流帧格式发送一次并读取响应，token 由原 102 登录取得：

```text
call(211, token, new OrderItemDTO(productId, 2));
call(210, token); // List<CartLineDTO>
OrderDto order = (OrderDto) call(213, token).getData();
RefundDTO refund = (RefundDTO) call(220, token,
        new RefundRequest(order.getId(), "申请售后退款")).getData();
call(310, adminToken); // 客服管理员查询售后记录
call(311, adminToken, new RefundReviewRequest(refund.getId(), true, "已核实，通过"));
TicketDTO ticket = (TicketDTO) call(230, token,
        new OpenTicketRequest(order.getId(), "退款咨询", "请问处理结果？")).getData();
call(232, adminToken, new TicketReplyRequest(ticket.getId(), "已完成课程演示退款记账"));
call(233, token, ticket.getId());
```

这是调用示意，前端新增控制器时可复用原 SocketConnection；无需修改服务器地址和原商品/登录接口。

## 验收

2026-12-04 执行 `mvn clean test package`：**79 项测试通过，0 失败、0 错误、0 跳过**，可执行 jar 已生成。

- 新增 22 项：18 项业务测试、3 项协议测试、1 项真实 Socket 完整流程测试；原 57 项继续通过。
- 验证购物车持久化、账号隔离、实时计价、删除商品处理、缺货与写盘失败回滚、并发结算只生成一次订单。
- 验证退款金额快照、权限、拒绝后重新申请、重复/并发审核只恢复一次库存、库存溢出与写盘失败回滚。
- 验证工单订单归属、多轮对话、服务端作者身份、关闭后只读、越权防护、文本限制和写盘失败不追加消息。
- 验证旧格式合成快照升级后原账号/订单保留、ID 继续递增，以及重新打开文件后新业务记录保留。
- 真实 Socket 覆盖 token 跨连接读购物车、结算、售后申请、管理员审核、订单状态、客服回复/关闭、错误请求后的后续帧。

测试不修改正式 `data/`。前端新增页面尚未实现，UI 联调需前端同学根据此文档接入。
