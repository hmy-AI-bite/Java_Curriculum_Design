# W2 接口与兼容说明

最新更新（2026-12-09）：已同步前端 `2363a63`，后端为协议 2.4，新增 [字段搜索与原子增减购物车](api-frontend-2.4.md)。
下文同步基线与“未合入前端”的说明记录 W2 历史状态；当前交付情况见 README。
common.ProductQuery 保留两参数构造器，追加 `(keyword, category, field)`；未带 field 的请求行为不变。

更新：2026-12-04，持久化已替换为 Java 文件读写，原接口继续兼容；新增业务接口见 [购物车、售后退款与客服](api-business.md)。

原接口基线：2026-11-23。后端同步基线为 `main@7b2b35b`；前端 v2 契约来源为
`origin/deliverable/frontend-v2@4512171`，该提交的 `src/com/ascent/shared` 原样引入。
未合入前端 UI、控制器或 MockServer。本文说明真实文件存储后端的行为。
shared 已追加 2.1/2.2/2.3 业务操作码、NOT_FOUND 错误码及 OrderDto.status/getStatus()/setStatus()；
原字段、构造器、操作码及 serialVersionUID=1 保留。前端 UI 和控制器未修改。

## 1. 两种协议

同一 `127.0.0.1:5150` 服务支持两种帧格式，共用 Auth/Product/Order Service。

| 协议 | 请求 | 响应 | 身份 |
|---|---|---|---|
| 主线 common | `writeObject(new Request(op, payload))` | `Response`，数字 code | 当前 Socket 的 ClientSession |
| 前端 shared v2 | `writeInt(op)`，随后依次 `writeObject` 参数 | `Result<T>`，字符串 errorCode | 显式 token，可跨连接 |

双方先创建 ObjectOutputStream、flush，再创建 ObjectInputStream。每次发送前 reset 对象流缓存，随后写请求并 flush。
每个连接串行请求、串行读取响应。两套响应信封和错误码不能混用；2.1 新增接口明确复用部分 common DTO，类型见新增接口表。

连接握手限时 5 秒，后续读取连续空闲 5 分钟后关闭；最多同时处理 64 个长连接，
超过上限的新连接会立即关闭，客户端应稍后重试。v2 重连后可继续使用未过期的 token；
common 的身份绑定连接，重新连接需要重新登录。服务端停服会主动关闭活动 Socket。

启动日志显示“服务端已启动”后等待客户端属于正常状态。浏览器访问会发送 `GET `，
原始异常头 `47455420` 即它的十六进制；这不是 HTTP 网页服务，应启动前端 v2 的 Swing 客户端。
现在此类误连会给出协议提示并仅关闭该连接，不影响后续合法客户端。

主线旧 `util.ProtocolPort` 的裸数据客户端不在上述兼容范围；它没有统一响应信封。

## 2. 主线 common 接口

已有操作码均保留，由“未实现”变为真实服务。

| op | payload | Response.data | 权限 |
|---|---|---|---|
| 1 LOGIN | LoginRequest | UserDTO | 公开 |
| 2 REGISTER | RegisterRequest | UserDTO | 公开，注册不自动登录 |
| 10 LIST_PRODUCTS | ProductQuery 或 null | List<ProductDTO> | 公开 |
| 11 GET_PRODUCT | Integer 或 Long 商品 ID | ProductDTO | 公开 |
| 20 CREATE_ORDER | CreateOrderRequest | OrderDTO | 登录 |
| 21 LIST_ORDERS | null | List<OrderDTO> | 登录，仅本人 |
| 30 ADMIN_SAVE_PRODUCT | ProductDTO | ProductDTO | 管理员 |
| 31 ADMIN_DELETE_PRODUCT | Integer 或 Long 商品 ID | Boolean.TRUE | 管理员 |

补充约定：

- ID 必须为正整数；保存商品时 id=0 新增，id>0 更新，不存在的更新返回 NOT_FOUND。
- Integer 继续支持，另接受 Long，以匹配 DTO 的 long 主键；不接受 Double、字符串 ID。
- ProductQuery 两个条件按 AND 组合。keyword 匹配名称、CAS、分子式的子串，category 精确匹配。
  条件为 null 或去首尾空白后为空时不筛选。ASCII 字母不区分大小写；`%`、`_` 按普通字符处理。
- 新增商品允许价格/库存为 0，不允许负数；名称不能为空。库存更新值表示绝对库存数。
- 商品详情/删除不存在返回 1004；商品被历史订单引用时禁止删除，返回 1003。
- 订单请求只采信 productId、quantity，重复商品合并数量；空订单、非正数量及数量/金额溢出返回 1003。
- 金额为 long 分；订单总额和名称、单价快照从服务端文件取值，不信客户端传的价格。
- LIST_ORDERS 不接受 userId 或其他参数，按当前连接的登录用户过滤，按订单 ID 倒序。
- 重新发送 LOGIN 会先清除当前连接旧身份；登录失败后不能继续沿用旧管理员身份。
- 未登录订单操作和非管理员商品写操作均返回 1002；未知操作返回 5001。
- 成功 code=0，失败 data=null。其余数字错误码仍见 `common/ErrorCode.java`。

### DTO 的增量变化（需要告知联调同学）

原有字段、构造器、类名、serialVersionUID=1 均保留，仅增加：

| DTO | 新字段/访问方法 | 用途 |
|---|---|---|
| ProductDTO | spec / getSpec() | 规格，与 stock 独立；原构造器仍可用，新增带 spec 的重载 |
| OrderItemDTO | productName / getProductName() | 下单名称快照，仅响应有意义 |
| OrderItemDTO | unitPriceCents / getUnitPriceCents() | 下单单价快照（分），仅响应有意义 |

旧 common 客户端可继续使用原构造器并忽略新增字段；需要展示新字段时使用更新后的 common 包。
新增字段遵循 Java 序列化的增量字段兼容规则。收到旧版请求时，缺失字段为 null/0。
旧版商品更新不带 spec 时保留文件中已有规格。
保存响应在同一个文件修改操作中返回实际保存值，保留的 spec 也会正确返回，而非回显请求中的 null。

## 3. 前端 shared v2 接口

`Protocol.VERSION` 为 2.3，向下兼容原 2.0 接口。OrderDto 增加 status 字段，其余既有字段、操作码、构造器和序列化版本保留。
参数均由 writeObject 写出，302 的商品 ID 也应为装箱 Integer。

| op | 参数顺序 | Result.data | 权限 |
|---|---|---|---|
| 100 GET_CATEGORIES | 无 | List<String>，去重排序 | 公开 |
| 101 GET_PRODUCTS | String category | List<ProductDto> | 公开 |
| 102 LOGIN | String username, String password | LoginResult(token, UserDto) | 公开 |
| 103 REGISTER | String username, String password | Boolean.TRUE | 公开 |
| 104 GET_ALL_PRODUCTS | 无 | List<ProductDto> | 公开 |
| 105 SEARCH_PRODUCTS | String keyword | List<ProductDto> | 公开 |
| 200 PLACE_ORDER | String token, List<CartItemDto> | OrderDto | 登录 |
| 201 LIST_ORDERS | String token | List<OrderDto> | 登录，仅 token 对应用户 |
| 300 ADMIN_CREATE_PRODUCT | String token, ProductDto(id=0) | ProductDto | 管理员 |
| 301 ADMIN_UPDATE_PRODUCT | String token, ProductDto(id>0) | Boolean.TRUE | 管理员 |
| 302 ADMIN_DELETE_PRODUCT | String token, Integer productId | Boolean.TRUE | 管理员 |

v2 的金额为 BigDecimal 元，后端精确转换为 long 分；管理员传入超过分精度的非零小数返回 VALIDATION_ERROR，
不会静默舍入。CartItemDto 的名称/单价完全忽略，仅取 ID 和数量。OrderLineDto 返回文件持久化的名称和单价快照。

token 由服务端生成，空/伪造/过期 token 返回 UNAUTHENTICATED。有效期两小时，成功的需鉴权请求滑动续期。
关闭 Socket 不登出，服务重启后全部 token 失效。普通用户即使持有合法 token，也不能调用300–399 范围内已定义的管理操作。

已知操作发生业务失败仍保持连接，后续请求可继续。未知操作因为无法判断参数长度，返回 UNKNOWN_OP 后关闭连接。
如果帧缺少参数或对象流已损坏，会关闭连接；不能将损坏的流当成可恢复的业务失败。

| 场景 | v2 errorCode |
|---|---|
| 登录账号/密码不匹配 | AUTH_FAILED |
| token 失效 | UNAUTHENTICATED |
| 普通用户调用管理操作 | PERMISSION_DENIED |
| 注册用户名重复 | USER_EXISTS |
| 参数非法、金额溢出、删除已被订单引用的商品 | VALIDATION_ERROR |
| 商品不存在 | PRODUCT_NOT_FOUND |
| 库存不足 | STOCK_NOT_ENOUGH |
| 原 200 接口空购物车 | EMPTY_CART |
| 新 213 接口空购物车/重复退款审核/工单已关闭 | VALIDATION_ERROR |
| 新业务资源不存在或不属于本人 | NOT_FOUND |
| 文件读写异常 | DB_ERROR |
| 未知操作码 | UNKNOWN_OP |
| 其他未预期异常 | INTERNAL_ERROR |

### 当前实现与前端契约的对应

1. 数据使用 Java 标准库对象序列化，不使用数据库。UserDto.authority 由服务端 Role 转换，structure 对应 image。
2. 既有 v2 商品/订单金额仍为 BigDecimal 元；新增退款和购物车复用的 common DTO 金额为 long 分，详见新文档。
3. 订单号仍为 yyyyMMddHHmmss-ID，createdAt 仍为 ISO 本地时间字符串。
4. 密码继续保存 PBKDF2 哈希和独立随机盐；文本导入仍使用 UTF-8。
5. v2 的 DB_ERROR 名称为兼容现有前端保留，现在表示文件访问错误。
6. 新运行文件是 data/ascent-store.bin；配置键为 store.path。旧运行数据已备份，新服务不会读取旧数据库。

## 4. 请求示例

common（同一个连接先登录再下单）：

```text
out.reset();
out.writeObject(new Request(OpCode.LOGIN, new LoginRequest("user1", "1")));
out.flush();
Response login = (Response) in.readObject();
// 先检查 login.isOk()
out.reset();
out.writeObject(new Request(OpCode.CREATE_ORDER,
        new CreateOrderRequest(Arrays.asList(new OrderItemDTO(1, 2)))));
out.flush();
Response order = (Response) in.readObject();
```

v2（与前端 SocketConnection 的发送方式一致）：

```text
out.reset();
out.writeInt(Protocol.OP_LOGIN);
out.writeObject("user1");
out.writeObject("1");
out.flush();
Result<?> login = (Result<?>) in.readObject();
// 先检查 login.isOk()
String token = ((LoginResult) login.getData()).getToken();
out.reset();
out.writeInt(Protocol.OP_LIST_ORDERS);
out.writeObject(token);
out.flush();
Result<?> history = (Result<?>) in.readObject();
```

新增购物车、售后退款、客服工单见 [业务扩展接口](api-business.md)。没有新增真实支付、物流或登出操作。下单没有请求幂等键；网络超时后先查本人订单确认结果，避免自动重试产生重复订单。

发货、收货、商品评价、库存预警与统计见 [2.2/2.3 扩展接口](api-priority.md)，包括公开 106 的无 token 帧格式及退款状态恢复规则。
