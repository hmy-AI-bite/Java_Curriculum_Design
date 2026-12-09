package com.ascent.shared.dto;

import java.io.Serializable;

/**
 * 字段搜索参数（协议 107）。
 *
 * <p>
 * 只传一个对象、不带 token：{@code field} 取 {@code all / name / cas / formula}，
 * 大小写与首尾空白由服务端归一；未知值退回 {@code all}。关键字为空表示不过滤。
 * </p>
 *
 * @author ascent
 * @version 2.4
 */
public final class ProductQuery implements Serializable {

	private static final long serialVersionUID = 1L;

	/** 搜索字段；null 或未知值等同 all。 */
	private final String field;

	/** 关键字；null 或空白表示不过滤。 */
	private final String keyword;

	/**
	 * 构造。
	 *
	 * @param field   搜索字段
	 * @param keyword 关键字
	 */
	public ProductQuery(String field, String keyword) {
		this.field = field;
		this.keyword = keyword;
	}

	/**
	 * 搜索字段。
	 *
	 * @return 字段
	 */
	public String getField() {
		return field;
	}

	/**
	 * 关键字。
	 *
	 * @return 关键字
	 */
	public String getKeyword() {
		return keyword;
	}

	public String toString() {
		return "ProductQuery[field=" + field + ", keyword=" + keyword + "]";
	}
}
