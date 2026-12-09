# 前端新增需求对应的后端接口（协议 2.4）

更新：2026-12-09。已同步 `origin/deliverable/frontend-v2@2363a63`，在其基础上完成字段搜索和原子增减购物车。
实现仅修改后端、共享契约、测试与文档；没有额外修改 `src/com/ascent/client`、`src/com/ascent/ui` 或 MockServer。
排序由前端现有实现处理。数据继续使用 Java 文件快照，不使用 SQL。

## 接口与兼容

| 能力 | v2 操作码与顺序 | 返回 `Result.data` | 权限 |
|---|---|---|---|
| 字段搜索 | `107` → `shared.dto.ProductQuery` | `List<shared.dto.ProductDto>` | 公开，无 token |
| 原子增减购物车 | `214` → `String token` → `common.dto.CartDelta` | `List<common.dto.CartLineDTO>` | 登录，仅本人 |

以上箭头表示先 `writeInt(op)`，再依次 `writeObject`，每次请求写完 flush，读取一个 Result。
双方先创建 ObjectOutputStream 并 flush，再创建 ObjectInputStream；每次发送前 reset。

**与原提案的差异**：`backend-handoff.md` 提到 107 参数数量为 token + payload，但实际 105 只接收一个 keyword，100–199 也属于公开接口。
因此 107 **只接收一个查询 DTO，不发送 token，也不附加 null**。多发一个对象会破坏后续 Socket 分帧。
旧 `105` 搜索、`211` 绝对数量设置以及其他操作码和返回类型保持兼容。
当前前端继续使用旧调用，无需修改即可运行；切换到新接口的示例见后文。

common 协议对应关系：

- 字段搜索复用 `10 LIST_PRODUCTS`：`new com.ascent.common.dto.ProductQuery(keyword, category, field)`，返回 `List<ProductDTO>`。
  原两参数构造器仍可用；`null` payload 仍返回全部商品。此接口公开。
- 增量购物车新增 `44 ADD_CART_ITEM`：payload 为 `CartDelta`；同一连接先登录，从 ClientSession 取得本人身份，返回 `List<CartLineDTO>`。

## 字段搜索

新 DTO：`com.ascent.shared.dto.ProductQuery(String field, String keyword)`，可序列化，serialVersionUID=1。
它与 common 包中的同名 DTO 是两个不同的传输类型，不能混发；同时导入时请使用完整类名。

- `field` 支持 `all`、`name`、`cas`、`formula`，去除首尾空白并忽略大小写；null、空白或未知字段退回 `all`。
- `keyword` 去除首尾空白，使用 `Locale.ROOT` 忽略大小写做普通子串匹配；null、空串或纯空白不进行关键字过滤。
- `all` 与旧 105 一致，只搜索名称、CAS、分子式。分类通过原 101 或 common 查询的 category 筛选，不作为关键字字段。
- `%`、`_` 等均作为普通文字；字段本身为 null 时不匹配非空关键字。
- 返回全部匹配项，按商品 ID 升序；没有服务端分页或新增排序，继续使用前端现有排序。
- 整个 payload 为 null、String 或 common.ProductQuery 时返回 `VALIDATION_ERROR`，不能省略查询对象。
- v2 商品价格仍是 `BigDecimal` 元，common 商品价格仍是 long 分。

## 原子增减购物车

新 DTO：`com.ascent.common.dto.CartDelta(long productId, int delta)`，可序列化，serialVersionUID=1。

- `productId > 0`；`delta` 必须非零，零值返回 `VALIDATION_ERROR`。
- 读取当前数量、精确加减、校验商品和实时库存、写入购物车，在同一次 FileStore 事务中完成。
- 正数增加，负数减少；新数量不大于零时移除该行。不存在的行按零计算，负增量不创建负数量。
- 保留的正数量必须对应现存商品且不能超过库存；购物车不预占、不扣库存，结算时仍重新核价和验库存。
- 商品已删除时允许用负增量将残留购物车行移除；结果仍为正数则返回 `NOT_FOUND`。
- 正向 int 溢出返回 `VALIDATION_ERROR`，不会变成负数而误删商品。
- 越库存返回 `STOCK_NOT_ENOUGH`；鉴权失败返回 `UNAUTHENTICATED`；写盘失败返回 `DB_ERROR`。
  失败不会落盘，不影响原购物车或库存；common 返回对应数字错误码。
- 返回整个本人购物车，商品快照中的 `priceCents` 仍以分为单位。
- 该操作防止并发覆盖，**不提供请求去重**。同一增量成功执行两次就会累计两次。
  发生 IO 超时、连接断开等结果不确定的情况，先重新查询购物车，再决定是否补操作。
  当前前端 `SocketConnection` 有 IO 自动重试机制；前端切换 214 时需关闭该连接的自动续期重试
  （`setRenewEnabled(false)`），由上层重新登录并刷新数量后再操作。收到确定的 UNAUTHENTICATED 响应后可重新登录再发。
  旧 211 仍适用于可安全重发的绝对数量设置。

## 前端后续接入示例

下例展示真实协议的参数顺序，不是此次已修改的前端代码。

```text
// 公开字段搜索：只有查询对象，没有 token。
Result<?> found = connection.call(Protocol.OP_SEARCH_PRODUCTS_V2,
        new com.ascent.shared.dto.ProductQuery("formula", "C9H8"));
// found.getData(): List<shared.dto.ProductDto>；沿用现有商品列表解析。

// 增量加购：token 不能省略。专用连接关闭自动重试，避免结果不确定时重复累计。
connection.setRenewEnabled(false);
Result<?> added = connection.call(Protocol.OP_ADD_CART_ITEM, token,
        new com.ascent.common.dto.CartDelta(productId, quantity));
// added.getData(): List<common.dto.CartLineDTO>；沿用现有购物车列表解析。
```

前端待接入位置：`SocketProductController`/`ProductPanel` 传搜索范围，`SocketCartController.addQuantity` 改为 214。
不要只添加新常量就认为 UI 已调用新接口。当前客户端功能仍由本地过滤和 210 + 211 实现。
新增共享类和 Protocol 需与正式后端同步编译；不要将新接口请求发给旧服务器或 MockServer。

## 验证

- 商品字段隔离、分类组合、空白/未知字段降级、字面量匹配及旧 105 行为。
- 增量加减、清零移除、重启持久化、本人隔离、删除商品移除、库存不足、数量溢出及写盘失败回滚。
- 不同 FileStore 与同账号两个 Socket 连接并发加购不丢数量，竞争库存时不超过库存。
- 新操作的类型、登录校验和错误响应后继续请求；旧 211 继续可用。
- 真实前端控制器连接生产 SocketServer，完成购物车、结算、发货收货、评价及回复/筛选、工单、退款和统计。
- 全量构建和验收结果见 [2026-12-09 验证记录](verification-20261209.txt)。
