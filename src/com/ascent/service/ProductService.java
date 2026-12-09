package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.dto.ProductDTO;
import com.ascent.common.dto.ProductQuery;
import com.ascent.dao.ProductDao;

import java.io.IOException;
import java.util.List;

/** 商品业务校验和文件读写异常转换；权限由请求入口统一检查，DAO 不接触客户端身份。 */
public final class ProductService {
    private final ProductDao productDao;

    public ProductService(ProductDao productDao) {
        this.productDao = productDao;
    }

    /** 公开查询，支持指定名称/CAS/分子式字段，并与分类组合筛选；旧请求保持三字段搜索。 */
    public List<ProductDTO> list(ProductQuery query) throws AppException {
        try {
            return productDao.list(query);
        } catch (IOException e) {
            throw new AppException(ErrorCode.SERVER_ERROR, "商品查询失败", e);
        }
    }

    /** 非法 ID 与合法但不存在的 ID 分别返回 VALIDATION 和 NOT_FOUND。 */
    public ProductDTO get(long id) throws AppException {
        validateId(id);
        try {
            return productDao.find(id).orElseThrow(() ->
                    new AppException(ErrorCode.NOT_FOUND, "商品不存在"));
        } catch (IOException e) {
            throw new AppException(ErrorCode.SERVER_ERROR, "商品查询失败", e);
        }
    }

    /** id=0 新增；id>0 更新。权限由服务端 Dispatcher 校验。 */
    public ProductDTO save(ProductDTO product) throws AppException {
        if (product == null || product.getId() < 0 || product.getName() == null
                || product.getName().trim().isEmpty() || product.getPriceCents() < 0 || product.getStock() < 0) {
            throw new AppException(ErrorCode.VALIDATION, "商品名称不能为空，ID、价格和库存不能为负数");
        }
        try {
            return productDao.save(product).orElseThrow(() ->
                    new AppException(ErrorCode.NOT_FOUND, "商品不存在"));
        } catch (IOException e) {
            throw new AppException(ErrorCode.SERVER_ERROR, "商品保存失败", e);
        }
    }

    /** 保留订单的引用完整性；已售商品可调整库存为 0，但不能物理删除。 */
    public boolean delete(long id) throws AppException {
        validateId(id);
        try {
            if (!productDao.delete(id)) throw new AppException(ErrorCode.NOT_FOUND, "商品不存在");
            return true;
        } catch (IOException e) {
            throw new AppException(ErrorCode.SERVER_ERROR, "商品删除失败", e);
        }
    }

    private static void validateId(long id) throws AppException {
        if (id <= 0) throw new AppException(ErrorCode.VALIDATION, "商品 ID 必须为正整数");
    }
}
