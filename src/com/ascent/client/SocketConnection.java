package com.ascent.client;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;

import com.ascent.shared.ApiException;
import com.ascent.shared.ErrorCode;
import com.ascent.shared.Protocol;
import com.ascent.shared.Result;

/**
 * v2 协议的 socket 连接：发操作码 + 参数，收 {@link Result}。
 *
 * <p>
 * 设计取舍：
 * </p>
 * <ul>
 * <li>所有方法 {@code synchronized}：一个控制器只被一个后台任务使用，串行化足够；</li>
 * <li>连接懒建立，断线后下次调用自动重连；</li>
 * <li>业务失败（{@code Result.fail}）抛 {@link ApiException}，<b>不断开连接</b>，
 * 因为服务端状态是好的；</li>
 * <li>IO 异常断开连接并抛出，界面提示“连接失败”，下次重试会重新连；</li>
 * <li>读超时由 {@code soTimeout} 控制，避免界面永远等待。</li>
 * </ul>
 *
 * @author ascent
 * @version 2.0
 */
public class SocketConnection {

	/** 服务器地址。 */
	private final String host;

	/** 服务器端口。 */
	private final int port;

	/** socket。 */
	private Socket socket;

	/** 输出流。 */
	private ObjectOutputStream out;

	/** 输入流。 */
	private ObjectInputStream in;

	/** 全局续期钩子，由界面层注册；null 表示不自动续期。 */
	private static volatile Renewer renewer;

	/** 本连接是否允许自动续期；登录连接必须关闭，否则会递归。 */
	private boolean renewEnabled = true;

	/**
	 * 续期钩子：连接断开时用它把旧 token 换成新的。
	 */
	public interface Renewer {

		/**
		 * 换一个新 token。
		 *
		 * @param oldToken 失效的 token
		 * @return 新 token，无法续期返回 null
		 */
		String renew(String oldToken);
	}

	/**
	 * 注册全局续期钩子。
	 *
	 * @param hook 钩子，null 表示取消
	 */
	public static void setRenewer(Renewer hook) {
		renewer = hook;
	}

	/**
	 * 是否允许自动续期（登录连接应设为 false）。
	 *
	 * @param enabled 允许为 true
	 */
	public void setRenewEnabled(boolean enabled) {
		this.renewEnabled = enabled;
	}

	/**
	 * 连接默认服务器。
	 */
	public SocketConnection() {
		this(Protocol.DEFAULT_HOST, Protocol.DEFAULT_PORT);
	}

	/**
	 * 连接指定服务器。
	 *
	 * @param host 地址
	 * @param port 端口
	 */
	public SocketConnection(String host, int port) {
		this.host = host;
		this.port = port;
	}

	/**
	 * 发一次请求并等待响应。
	 *
	 * <p>
	 * 如果连接断开并且第一个参数是字符串 token，会先尝试一次自动续期
	 * （{@link #setRenewer(Renewer)}），成功后用新 token 重试一次；
	 * 续期失败才把 IO 异常抛给调用方。
	 * </p>
	 *
	 * @param opCode  操作码
	 * @param payload 参数，按协议约定顺序
	 * @return 服务端返回的结果（一定是成功的，失败已转成异常）
	 * @throws IOException  网络故障，连接已关闭
	 * @throws ApiException 业务失败，连接仍可用
	 */
	public synchronized Result<?> call(int opCode, Object... payload)
			throws IOException, ApiException {
		try {
			return callOnce(opCode, payload);
		} catch (ApiException error) {
			// 服务端重启后旧 token 失效，但连接本身是好的，返回的是业务错误；
			// 这种情况也要续期一次，否则用户会看到“请重新登录”。
			if (!isSessionExpired(error)) {
				throw error;
			}
			String renewed = renewOnce(payload);
			if (renewed == null) {
				throw error;
			}
			payload[0] = renewed;
			return callOnce(opCode, payload);
		} catch (IOException error) {
			String renewed = renewOnce(payload);
			if (renewed == null) {
				throw error;
			}
			payload[0] = renewed;
			return callOnce(opCode, payload);
		}
	}

	/**
	 * 发一次请求，但**不**做续期重试。
	 *
	 * <p>
	 * 协议 2.4 的 214（原子增减购物车）不幂等：如果服务端已经处理、
	 * 只是响应丢失，自动重试会重复加减。这类请求必须用本方法，
	 * 失败后由调用方重新查询状态再决定下一步。
	 * </p>
	 *
	 * @param opCode  操作码
	 * @param payload 参数
	 * @return 服务端返回的结果
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败
	 */
	public synchronized Result<?> callNoRenew(int opCode, Object... payload)
			throws IOException, ApiException {
		boolean previous = renewEnabled;
		renewEnabled = false;
		try {
			return call(opCode, payload);
		} finally {
			renewEnabled = previous;
		}
	}

	/**
	 * 判断业务失败是不是“会话失效”。
	 *
	 * @param error 业务异常
	 * @return 是返回 true
	 */
	private static boolean isSessionExpired(ApiException error) {
		return ErrorCode.UNAUTHENTICATED.equals(error.getErrorCode());
	}

	/**
	 * 连接断开时调用续期钩子换一个新 token。
	 *
	 * @param payload 请求参数
	 * @return 新 token，无法续期返回 null
	 */
	private String renewOnce(Object[] payload) {
		Renewer hook = renewer;
		if (!renewEnabled || hook == null || payload.length == 0 || !(payload[0] instanceof String)) {
			return null;
		}
		String oldToken = (String) payload[0];
		if (oldToken == null || oldToken.isEmpty()) {
			return null;
		}
		try {
			return hook.renew(oldToken);
		} catch (RuntimeException ignored) {
			return null;
		}
	}

	/**
	 * 真正发一次请求。
	 *
	 * @param opCode  操作码
	 * @param payload 参数
	 * @return 结果
	 * @throws IOException  网络故障
	 * @throws ApiException 业务失败
	 */
	private Result<?> callOnce(int opCode, Object... payload) throws IOException, ApiException {
		ensureConnected();
		try {
			// 清空对象句柄缓存：否则同一个 DTO 第二次发送会被写成引用，
			// 对端拿到的是第一次的旧值（例如库存永远不更新）。
			out.reset();
			out.writeInt(opCode);
			for (Object item : payload) {
				out.writeObject(item);
			}
			out.flush();

			Object response = in.readObject();
			if (!(response instanceof Result)) {
				throw new IOException("协议错误：响应不是 Result，实际是 "
						+ (response == null ? "null" : response.getClass().getName()));
			}
			Result<?> result = (Result<?>) response;
			if (!result.isOk()) {
				throw new ApiException(result.getErrorCode(), result.getMessage());
			}
			return result;
		} catch (ClassNotFoundException e) {
			closeQuietly();
			throw new IOException("无法识别的响应类型", e);
		} catch (SocketTimeoutException e) {
			closeQuietly();
			throw new IOException("请求超时（" + Protocol.READ_TIMEOUT_MILLIS + "ms）", e);
		} catch (IOException e) {
			closeQuietly();
			throw e;
		}
	}

	/**
	 * 确保连接可用，必要时重连。
	 *
	 * @throws IOException 连接失败
	 */
	private void ensureConnected() throws IOException {
		if (socket != null && socket.isConnected() && !socket.isClosed()) {
			return;
		}
		closeQuietly();
		Socket fresh = new Socket();
		try {
			fresh.connect(new InetSocketAddress(host, port), Protocol.CONNECT_TIMEOUT_MILLIS);
			fresh.setSoTimeout(Protocol.READ_TIMEOUT_MILLIS);
			fresh.setTcpNoDelay(true);
			// 顺序不能换：先写流头再读流头，两端对称
			ObjectOutputStream freshOut = new ObjectOutputStream(fresh.getOutputStream());
			freshOut.flush();
			ObjectInputStream freshIn = new ObjectInputStream(fresh.getInputStream());
			socket = fresh;
			out = freshOut;
			in = freshIn;
		} catch (IOException e) {
			try {
				fresh.close();
			} catch (IOException ignored) {
				// 忽略
			}
			throw new IOException("无法连接服务器 " + host + ":" + port, e);
		}
	}

	/**
	 * 关闭连接。重复调用安全。
	 */
	public synchronized void close() {
		closeQuietly();
	}

	/**
	 * 连接是否可用。
	 *
	 * @return 可用返回 true
	 */
	public synchronized boolean isConnected() {
		return socket != null && socket.isConnected() && !socket.isClosed();
	}

	/**
	 * 静默关闭，忽略异常。
	 */
	private void closeQuietly() {
		if (in != null) {
			try {
				in.close();
			} catch (IOException ignored) {
				// 忽略
			}
			in = null;
		}
		if (out != null) {
			try {
				out.close();
			} catch (IOException ignored) {
				// 忽略
			}
			out = null;
		}
		if (socket != null) {
			try {
				socket.close();
			} catch (IOException ignored) {
				// 忽略
			}
			socket = null;
		}
	}

	/**
	 * 把结果里的数据转成期望类型。
	 *
	 * @param result 结果
	 * @param type   期望类型
	 * @param <T>    类型
	 * @return 数据
	 * @throws ApiException 类型不符
	 */
	static <T> T require(Object data, Class<T> type) throws ApiException {
		if (!type.isInstance(data)) {
			throw new ApiException(ErrorCode.INTERNAL_ERROR,
					"响应类型不符，期望 " + type.getSimpleName() + "，实际 "
							+ (data == null ? "null" : data.getClass().getSimpleName()));
		}
		return type.cast(data);
	}
}
