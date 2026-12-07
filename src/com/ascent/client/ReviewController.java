package com.ascent.client;

import java.io.IOException;
import java.util.List;

import com.ascent.common.dto.ReviewDTO;
import com.ascent.common.dto.ReviewPageDTO;
import com.ascent.common.dto.ReviewQuery;
import com.ascent.common.dto.ReviewReplyRequest;
import com.ascent.common.dto.ReviewRequest;
import com.ascent.shared.ApiException;

/** 商品评价（106 / 240 / 241 / 330）。 */
public interface ReviewController {

	/** 公开分页查询某商品的评价。 */
	ReviewPageDTO list(ReviewQuery query) throws IOException, ApiException;

	/** 提交评价。 */
	ReviewDTO save(String token, ReviewRequest request) throws IOException, ApiException;

	/** 我的评价。 */
	List<ReviewDTO> mine(String token) throws IOException, ApiException;

	/** 管理员回复评价。 */
	ReviewDTO reply(String token, ReviewReplyRequest request) throws IOException, ApiException;

	/** 关闭连接。 */
	void close();
}
