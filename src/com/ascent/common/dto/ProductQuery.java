package com.ascent.common.dto;

import java.io.Serializable;

/**
 * 商品列表/搜索条件（W2）。
 *
 * <p>提示：keyword 允许为空；空字符串表示不过滤。
 * 使用集合进行普通子串匹配，% 和 _ 不作为通配符。</p>
 */
public final class ProductQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String keyword;
    private final String category;

    /** 旧序列化请求没有此字段时为 null，仍按全部字段匹配。 */
    private final String field;

    public ProductQuery(String keyword, String category) {
        this(keyword, category, null);
    }

    /** field 支持 all/name/cas/formula；空值或未知值按 all 处理。 */
    public ProductQuery(String keyword, String category, String field) {
        this.keyword = keyword;
        this.category = category;
        this.field = field;
    }

    public String getKeyword() {
        return keyword;
    }

    public String getCategory() {
        return category;
    }

    public String getField() {
        return field;
    }

    @Override
    public String toString() {
        return "ProductQuery{keyword='" + keyword + "', category='" + category + "'}";
    }
}
