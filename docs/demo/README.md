# 课程演示商品数据

2026-12-09 已向本机 `data/ascent-store.bin` 追加 **40 条商品**，当前共 **51 条**。
原 11 条商品、9 个账号及其他业务数据保持原值；导入前快照保存在
`data/ascent-store.bin.before-demo-20261209-174721-169.bak`。这些本地运行数据与备份仍不提交到 Git。

## 直接开始演示

在项目根目录启动正式后端和前端即可看到新目录；如客户端已开着，点“刷新”。

```powershell
java -jar target/ascent-server-1.0.0-SNAPSHOT-all.jar
# 在另一个终端启动客户端，或使用 start-client.bat
java -cp target/ascent-server-1.0.0-SNAPSHOT-all.jar com.ascent.ui.Ascentsys
```

已打包的新 jar 包含 `images/catalog-demo.png`。图片为自制文字占位图，标有“非实物图片 · 非结构图”，
避免沿用旧 `ss.jpg` 将 DNA 示意图当作所有商品的图片。前端 UI 和控制器代码没有改动。

- 用“维生素”搜索，展示商品列表、分类和价格排序。
- 用 CAS `50-81-7` 或分子式 `C6H8O6` 搜索，展示维生素 C 商品。
- “复合维生素B片”包含 60 片和 100 片两个规格，可展示规格排序和不同商品行。
- 8 条新增商品库存不大于默认阈值 10，其中口服补液盐散库存为 0，可展示库存预警及缺货校验。
- 商家新增商品请用 [表单样例](商家新增商品表单样例.txt)：主样例“维生素B2片（济维他）”和备选 40 片泡腾片均未提前导入。
- 表单样例还给出了修改库存、下单和退款后应看到的金额、库存变化。

## 文件用途

| 文件 | 用途 |
|---|---|
| [商家新增商品表单样例.txt](商家新增商品表单样例.txt) | 按管理后台真实 8 个字段依次填写，含未预置的主样例与备用样例 |
| [商品资料与来源.json](商品资料与来源.json) | 可读的 40 条商品资料，每条附来源地址、定位说明与化学字段来源 |
| [demo-products.properties](demo-products.properties) | UTF-8 导入文件，独立保存规格、价格和库存，不受旧文本导入格式限制 |
| [data-verification.txt](data-verification.txt) | 构建、导入、重复导入和原有业务数据保持不变的验收结果 |

名称、包装或型号参考厂家公开资料、药学数据中心及公开商品清单；查阅日期为 2026-12-09。
价格与库存全部设为课程演示值；分类是本项目展示分类。
CAS、分子式只填核实过的主要成分，不代表整个制剂；复方、中成药、器械及未核实项留空。
数据不包含用法用量或疗效建议，也不把历史产品目录当作当前批准状态或真实销售资质。

部分来源：

- [海王福药公开产品介绍，第6页的名称及包装](https://hwswbik.neptunus.com/static/file/%E6%B5%B7%E7%8E%8B%E7%A6%8F%E8%8D%AF%E4%BA%A7%E5%93%81%E6%83%85%E5%86%B5%E4%BB%8B%E7%BB%8D20241107.pdf#page=6)。
- [华润三九曲安奈德益康唑乳膏的规格和包装](https://www.999.com.cn/pfoutsideuse/2023-12-12/494363.html)。
- [药学数据中心维生素C泡腾片的30片/40片包装资料](https://pharm.ncmi.cn/zysjk/ypjkyp/202312/t20231205_400558.html)。
- [公开药品清单，名称与规格](https://www.psbc.com/cn/grfw/tzlc/bx/hlwbxxxpl/cpfwgg/202508/P020260106549906754124.pdf)。
- [鱼跃公开商品型号](https://mallcloud.yuyue.com.cn/)、[海氏海诺创可贴目录的型号及尺寸](https://www.hynautgroup.cn/wp-content/uploads/2020/10/11-Adhesive-Bandage-Brochure-HYNAUT-2020-version.pdf#page=8)。
- [PubChem 维生素C](https://pubchem.ncbi.nlm.nih.gov/compound/50-81-7)、[核黄素（维生素B2）](https://pubchem.ncbi.nlm.nih.gov/compound/83-88-5)。

## 换电脑或重复导入

`product.db` 是旧格式，只有首次启动时读取，并将规格开头数字当作库存；本次不改动它。
对已经有 `data/ascent-store.bin` 的项目，仅修改旧文本不会更新运行数据，因此使用显式导入工具。

先正常启动一次后端以初始化原用户和商品，然后停止后端，再执行下列命令：

```powershell
# 默认预览，不修改存储。
java -cp target/ascent-server-1.0.0-SNAPSHOT-all.jar com.ascent.tools.ImportDemoCatalog docs/demo/demo-products.properties data/ascent-store.bin

# 确认路径正确后追加；本机已执行过，无需再执行。
java -cp target/ascent-server-1.0.0-SNAPSHOT-all.jar com.ascent.tools.ImportDemoCatalog docs/demo/demo-products.properties data/ascent-store.bin --apply
```

同名且同规格的商品会跳过，不重置已有价格、库存或商家编辑。
全部参数、金额和图片资源先验证，再使用 FileStore 的文件锁与整批原子保存。
首次有新增时在同目录保留带时间戳的完整快照；任何写盘失败均不发布半批商品。
不新增网络接口或数据库依赖。

如需恢复导入前状态，先关闭后端，再从上述 `before-demo` 快照恢复。
恢复完整快照会同时恢复当时的所有业务数据；本次没有自动执行恢复。
