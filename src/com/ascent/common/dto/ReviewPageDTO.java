package com.ascent.common.dto;

import java.io.Serializable;
import java.util.*;
import java.math.BigDecimal;

/** 平均分和星级分布统计全部评价；matchedCount/rows 服从评分筛选。 */
public final class ReviewPageDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private final long productId;
    private final long reviewCount;
    private final BigDecimal averageRating;
    private final Map<Integer, Long> ratingCounts;
    private final long matchedCount;
    private final int page;
    private final int pageSize;
    private final List<ProductReviewDTO> rows;

    public ReviewPageDTO(long productId, long reviewCount, BigDecimal averageRating, Map<Integer, Long> ratingCounts, long matchedCount, int page, int pageSize, List<ProductReviewDTO> rows) {
        this.productId = productId;
        this.reviewCount = reviewCount;
        this.averageRating = averageRating;
        this.ratingCounts = Collections.unmodifiableMap(new LinkedHashMap<>(ratingCounts));
        this.matchedCount = matchedCount;
        this.page = page;
        this.pageSize = pageSize;
        this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
    }
    public long getProductId() { return productId; }
    public long getReviewCount() { return reviewCount; }
    public BigDecimal getAverageRating() { return averageRating; }
    public Map<Integer, Long> getRatingCounts() { return ratingCounts; }
    public long getMatchedCount() { return matchedCount; }
    public int getPage() { return page; }
    public int getPageSize() { return pageSize; }
    public List<ProductReviewDTO> getRows() { return rows; }
}
