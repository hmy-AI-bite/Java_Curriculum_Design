package com.ascent.client;

import com.ascent.shared.dto.LoginResult;
import com.ascent.shared.dto.UserDto;

/**
 * 客户端会话：保存登录令牌、当前用户，以及用于断线重连的登录凭据。
 *
 * <p>
 * 从 2.1 起购物车搬到服务端（协议 210-213），会话里不再保存商品列表，
 * 只做“我是谁”的载体；查询与修改购物车走 {@link CartController}。
 * </p>
 *
 * <p>
 * 凭据只保存在内存里，<b>不落盘</b>，退出登录即丢弃；用来在服务端重启或连接断开后
 * 自动重新登录一次（{@link SocketConnection} 的续期钩子）。
 * </p>
 *
 * <p>
 * 本类只在 Swing 事件分发线程里改，读操作可能发生在后台线程（续期），
 * 因此 {@link #update(LoginResult)} 做了同步。
 * </p>
 *
 * @author ascent
 * @version 2.2
 */
public class Session {

	/** 登录结果，包含 token 和用户；续期时整体替换。 */
	private volatile LoginResult login;

	/** 登录账号，可为 null（表示不能自动续期）。 */
	private final String username;

	/** 登录密码，可为 null；只在内存里，不落盘。 */
	private final String password;

	/**
	 * 构造会话（不带凭据，不能自动续期）。
	 *
	 * @param login 登录结果，不可为 null
	 */
	public Session(LoginResult login) {
		this(login, null, null);
	}

	/**
	 * 构造会话，并记下登录凭据用于断线续期。
	 *
	 * @param login    登录结果，不可为 null
	 * @param username 账号
	 * @param password 密码
	 */
	public Session(LoginResult login, String username, String password) {
		if (login == null || login.getToken() == null) {
			throw new IllegalArgumentException("登录结果不能为空");
		}
		this.login = login;
		this.username = username;
		this.password = password;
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

	/**
	 * 是否保存了登录凭据（可自动续期）。
	 *
	 * @return 有账号和密码返回 true
	 */
	public boolean canRelogin() {
		return username != null && !username.isEmpty() && password != null;
	}

	/**
	 * 登录账号。
	 *
	 * @return 账号，可能为 null
	 */
	public String username() {
		return username;
	}

	/**
	 * 登录密码。
	 *
	 * @return 密码，可能为 null
	 */
	public String password() {
		return password;
	}

	/**
	 * 用新的登录结果替换令牌（续期成功时调用）。
	 *
	 * @param fresh 新的登录结果
	 */
	public synchronized void update(LoginResult fresh) {
		if (fresh == null || fresh.getToken() == null) {
			return;
		}
		this.login = fresh;
	}
}
