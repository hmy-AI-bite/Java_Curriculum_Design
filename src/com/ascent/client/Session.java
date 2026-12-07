package com.ascent.client;

import com.ascent.shared.dto.LoginResult;
import com.ascent.shared.dto.UserDto;

/**
 * 客户端会话：保存登录令牌和当前用户。
 *
 * <p>
 * 从 2.1 起购物车搬到服务端（协议 210-213），会话里不再保存商品列表，
 * 只做“我是谁”的载体；查询与修改购物车走 {@link CartController}。
 * </p>
 *
 * <p>
 * 本类只在 Swing 事件分发线程里使用，不需要做线程同步。
 * </p>
 *
 * @author ascent
 * @version 2.1
 */
public class Session {

	/** 登录结果，包含 token 和用户。 */
	private final LoginResult login;

	/**
	 * 构造会话。
	 *
	 * @param login 登录结果，不可为 null
	 */
	public Session(LoginResult login) {
		if (login == null || login.getToken() == null) {
			throw new IllegalArgumentException("登录结果不能为空");
		}
		this.login = login;
	}

	/**
	 * 会话令牌。
	 *
	 * @return token
	 */
	public String token() {
		return login.getToken();
	}

	/**
	 * 当前用户。
	 *
	 * @return 用户
	 */
	public UserDto user() {
		return login.getUser();
	}

	/**
	 * 当前用户主键。
	 *
	 * @return 用户 id
	 */
	public int userId() {
		return login.getUser() == null ? 0 : login.getUser().getId();
	}

	/**
	 * 是否管理员。
	 *
	 * @return 管理员返回 true
	 */
	public boolean isAdmin() {
		return login.getUser() != null && login.getUser().isAdmin();
	}
}
