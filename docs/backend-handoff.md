# 给后端：搜索 / 排序 / 加购数量的接口提案

> 后端落实（2026-12-09）：107 字段搜索与 214 原子增减购物车已实现，协议为 2.4。
> 正式帧、边界规则和前端接入示例见 [接口 2.4](api-frontend-2.4.md)。
> 注意：107 是公开接口，只发送一个 shared.dto.ProductQuery；下文原提案所写 token + payload 参数数量不适用。
> 本文其余内容保留为原始提案；当前前端未切换到新增接口，排序沿用本地实现。

> 提出方：前端（`deliverable/frontend-v2`）
> 当前协议版本：2.3（`shared/Protocol.java`，由后端维护）
> 本文档只提提案，**不改协议、不改后端**；前端已经能独立工作，后端可自行决定是否采纳。

## 一、结论先说

| 需求 | 现在能不能用 | 建议 |
|---|---|---|
| 搜索按「名称 / CAS 号 / 分子式」区分字段 | 能（前端本地过滤） | 建议加 `107`，把过滤下推到服务端 |
| 商品按价格 / 库存 / 规格排序（各升降序） | 能（前端本地排序） | **不建议**改后端，数据量小、无分页，收益低 |
| 详情页按数量加购（一次加 N 件） | 能（前端先查再 `211` 覆盖） | 可选加 `214`，让“加 N 件”变成一次原子调用 |

前端当前实现不依赖任何新接口，所以**后端可以什么都不做**；下面的提案只是让语义更准确、并发更安全。

## 二、前端已实现的版本（不改协议）

文件：`src/com/ascent/ui/ProductPanel.java`、`src/com/ascent/ui/ProductDetailsDialog.java`、
`src/com/ascent/client/SocketCartController.java`。

- 主界面「搜索范围」下拉：全部字段 / 名称 / CAS 号 / 分子式。选择非「全部字段」时，前端用
  `OP_GET_ALL_PRODUCTS(104)` / `OP_SEARCH_PRODUCTS(105)` 拉到的全量列表做本地 `String.contains` 匹配（忽略大小写），
  `105` 只在「全部字段」下继续使用。
- 排序下拉：默认顺序、价格升/降、库存升/降、规格升/降。规格按开头的数字比较
  （`280g` → `280`），解析不出来的排最后。
- 详情页「数量」用 `JSpinner`（1 ~ 当前库存），加入购物车时先
  `OP_GET_CART(210)` 查现存数量，再 `OP_SET_CART_ITEM(211)` 写入 `现存 + N`。

代价：搜索字段变了但命中规则在客户端，管理端或别的客户端拿不到同样的语义；加购是
“读-改-写”，同一账号在两端同时加购时最后一次写入会覆盖前一次（概率极低，但存在）。

## 三、提案 A：`107 SEARCH_PRODUCTS_V2`（建议做）

### 报文

```text
opCode = 107
payload = shared.dto.ProductQuery { String field; String keyword; }
返回值   = List<shared.dto.ProductDto>
```

`field` 取值：`"all"` / `"name"` / `"cas"` / `"formula"`（大小写不敏感，空值按 `"all"` 处理）。
`keyword` 为空串时等价于返回全部商品。

### 服务端实现要点

- 新增 DTO `shared/dto/ProductQuery.java`（可序列化，两个 `String` 字段 + 全参构造）。
- `shared/Protocol.java` 增加 `public static final int OP_SEARCH_PRODUCTS_V2 = 107;`，
  并在 `Protocol` 的操作码注释与 `docs/protocol.md` 登记（不放进 `requiresLogin` 之外的特殊分支，
  游客是否可调由现有权限矩阵决定——建议与 `105` 一致，游客可调）。
- `V2Dispatcher` 增加分支：`case Protocol.OP_SEARCH_PRODUCTS_V2: return products.search((ProductQuery) payload);`
  （参数个数 2：token + payload，与 `105` 相同）。
- `ProductService` 增加 `List<ProductDTO> search(ProductQuery query)`：按 `field` 选择字段，
  对 `keyword` 做 `toLowerCase(Locale.ROOT).contains` 匹配；`formula` 匹配 `product.getFormula()`。
- 空关键字、null 关键字、未知 `field` 一律按“全部字段”处理，避免客户端传错就 500。

### 前端接入点（一行改动）

`src/com/ascent/client/SocketProductController.java`：

```text
@Override
public List<ProductDto> search(String keyword) throws IOException, ApiException {
    Result<?> result = connection.call(Protocol.OP_SEARCH_PRODUCTS_V2,
            new ProductQuery("all", keyword == null ? "" : keyword));
    return products(result);   // 现有的逐元素类型校验
}
```

`ProductPanel` 里“搜索范围 + 关键字”改传 `ProductQuery(field, keyword)`，本地过滤逻辑可以保留作为降级。

### 验收用例

| 用例 | 输入 | 期望 |
|---|---|---|
| A1 | `field=name, keyword=产品1` | 返回 1 条（产品1） |
| A2 | `field=cas, keyword=177904` | 返回 1 条（产品5，CAS 177904-48-8） |
| A3 | `field=formula, keyword=C12H22N2O1` | 返回 1 条（产品1） |
| A4 | `field=all, keyword=西药` | 返回西药类商品（名称/分类不含“西药”时为空也算符合现有 103 语义） |
| A5 | 空关键字 | 返回全部 11 条 |
| A6 | 旧客户端仍调 `105` | 行为不变 |

## 四、提案 B：`214 ADD_CART_ITEM`（可选）

### 报文

```text
opCode = 214
payload = common.dto.CartDelta { long productId; int delta; }
返回值   = List<common.dto.CartLineDTO>
```

`delta > 0` 加购，`delta < 0` 减购；扣减到 0 及以下时移除该行（与 `211` 传 0 的语义一致）。

### 服务端实现要点

- `common/dto/CartDelta.java`（或复用 `OrderItemDTO` 加 `delta` 字段，但建议独立类，避免混淆）。
- `Protocol.OP_ADD_CART_ITEM = 214`，`V2Dispatcher` 分支，`CartService.add(token, productId, delta)`：
  在同一个锁/事务里“读现有数量 → 计算新数量 → 校验库存 → 写回”，全程一次完成。
- 库存不足抛 `ApiException(ErrorCode.STOCK_NOT_ENOUGH, ...)`，与 `211` 保持一致。

### 前端接入点（一行改动）

`src/com/ascent/client/SocketCartController.java`：

```text
@Override
public List<CartLineDTO> addQuantity(String token, long productId, int quantity)
        throws IOException, ApiException {
    Result<?> result = connection.call(Protocol.OP_ADD_CART_ITEM,
            new CartDelta(productId, quantity));
    return lines(result);
}
```

`ProductDetailsDialog` / `ProductPanel` 的调用方不需要改动。

### 验收用例

| 用例 | 输入 | 期望 |
|---|---|---|
| B1 | 现有 1 件，`delta=3` | 购物车 4 件，库存不变 |
| B2 | 现有 4 件，`delta=-4` | 该行移除 |
| B3 | `delta=0` | 抛 `VALIDATION_ERROR` 或原样返回，二选一但要写进文档 |
| B4 | `delta` 超过库存 | `ApiException(STOCK_NOT_ENOUGH)`，购物车不变 |
| B5 | 同一账号两客户端并发加购 | 数量等于两次 delta 之和（这是本提案相对 `211` 的唯一收益） |

## 五、兼容与回滚

- 新操作码只增不改：`105`、`211` 永远保留，老客户端不受影响；后端上线新码后，前端把
  `search` / `addQuantity` 各改一行即可切换，回滚同样只改回来。
- 前端已把“字段过滤 / 排序 / 数量”做成纯展示层能力，即使后端不采纳，功能也不会退化。
- 若后端只采纳其中一个，**优先 `107`**：它改变的是“搜不到”这类功能正确性；`214` 只影响并发极端情况。

## 六、想自己验一下

后端本地验证不需要前端参与，直接用现有测试方式即可：

```bash
# 1) 起服务端
java -cp target/classes com.ascent.server.ServerMain

# 2) 用项目自带探针（客户端侧）
java -cp target/classes com.ascent.ui.Ascentsys
```

前端这边的对照证据：`docs/screenshots/main-sort.png`（排序 + 搜索范围）、
`docs/screenshots/details-qty.png`（数量输入），以及 `docs/frontend-v2.md` 第六节。

---

## 七、2026-12-09 联调结果与两个漏提交的文件

`main@545ce40`（协议 2.4）合并进本分支后，前端已接着把 107 / 214 用起来。联调时发现两件事：

### 1. `main@545ce40` 漏提交了两个被引用的类，`main` 本身编译不过

```
src/com/ascent/service/CartService.java:29: 错误: 找不到符号 CartDelta
src/com/ascent/server/V2Dispatcher.java:111: 错误: 找不到符号
        符号: 类 ProductQuery  位置: 包 com.ascent.shared.dto
```

树里只有 `common/dto/ProductQuery.java`，没有 `shared/dto/ProductQuery.java`；`CartDelta` 两个包里都没有。本分支已按文档语义补齐：

| 文件 | 形态 |
|---|---|
| `src/com/ascent/shared/dto/ProductQuery.java` | `implements Serializable`，`serialVersionUID = 1L`，构造 `(String field, String keyword)`，getter `getField()` / `getKeyword()` |
| `src/com/ascent/common/dto/CartDelta.java` | `implements Serializable`，`serialVersionUID = 1L`，构造 `(long productId, int delta)`，getter `getProductId()` / `getDelta()` |

**请后端 cherry-pick 或合回这两个文件**，否则 `main` 无法构建。若后端自己另写版本，务必保持上面的类名、包名、构造函数顺序和 `serialVersionUID = 1L`，否则 socket 反序列化会报 `InvalidClassException`。

### 2. 前端联调结果（`_check/CompatProbe`，对真实 `ServerMain`）

| 用例 | 结果 |
|---|---|
| 107 name 搜索「产品1」 | PASS |
| 107 cas 搜索 `177900-48-8` | PASS |
| 107 formula 搜索 `C12H22N2O1` | PASS |
| 107 未知字段退回全部（关键字「产品2」） | PASS |
| 214 增量 +2 | PASS |
| 214 增量 -1 | PASS |
| 214 复位 | PASS |

前端实现要点：214 走 `SocketConnection.callNoRenew()`，**关闭自动续期重试**（214 非幂等，重放会重复加减）；107 只传一个 `ProductQuery`、不带 token，且不返回分类过滤，客户端拿到结果后再本地套分类与排序。

