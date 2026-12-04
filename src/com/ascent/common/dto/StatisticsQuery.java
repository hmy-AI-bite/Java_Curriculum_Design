package com.ascent.common.dto;

import java.io.Serializable;

/** 按订单创建日期筛选，起止日包含在内；空日期表示不限制。 */
public final class StatisticsQuery implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String fromDate;
    private final String toDate;
    private final int topLimit;

    public StatisticsQuery(String fromDate, String toDate, int topLimit) {
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.topLimit = topLimit;
    }
    public String getFromDate() { return fromDate; }
    public String getToDate() { return toDate; }
    public int getTopLimit() { return topLimit; }
}
