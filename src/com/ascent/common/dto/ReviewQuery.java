package com.ascent.common.dto;

import java.io.Serializable;

/** 公开评价查询；rating=0 为全部，page 从 1 开始。 */
public final class ReviewQuery implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long productId;
    private final int rating;
    private final int page;
    private final int pageSize;

    public ReviewQuery(long productId, int rating, int page, int pageSize) {
        this.productId = productId;
        this.rating = rating;
        this.page = page;
        this.pageSize = pageSize;
    }
    public long getProductId() { return productId; }
    public int getRating() { return rating; }
    public int getPage() { return page; }
    public int getPageSize() { return pageSize; }
}
