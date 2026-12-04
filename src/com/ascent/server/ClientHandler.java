package com.ascent.server;

import com.ascent.common.ErrorCode;
import com.ascent.common.protocol.Request;
import com.ascent.common.protocol.Response;

import java.io.EOFException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OptionalDataException;
import java.io.StreamCorruptedException;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 一个客户端连接的处理器。
 *
 * <p>提示：这个类只做“读请求 -> 交给 Dispatcher -> 写响应”，
 * 不写业务逻辑，也不直接读写数据文件。</p>
 *
 * <p>对象流注意点：
 * <ul>
 *   <li>先创建 ObjectOutputStream 并 flush，再创建 ObjectInputStream，
 *       否则双方都可能卡在构造器里等对方发 header；</li>
 *   <li>一个连接内请求是串行的，不要用多个线程同时读写同一对 ObjectStream；</li>
 *   <li>客户端断开时 readObject 会抛 EOFException，这是正常退出。</li>
 * </ul>
 */
public final class ClientHandler implements Runnable {

    private static final Logger LOG = Logger.getLogger(ClientHandler.class.getName());

    private final Socket socket;
    private final RequestDispatcher dispatcher;
    private final V2Dispatcher v2Dispatcher;
    private final int handshakeTimeoutMillis;
    private final int idleTimeoutMillis;
    private final ClientSession session = new ClientSession();

    public ClientHandler(Socket socket, RequestDispatcher dispatcher, V2Dispatcher v2Dispatcher) {
        this(socket, dispatcher, v2Dispatcher, 5000, 300000);
    }

    /** 分别限制未完成握手和空闲连接，避免无效/遗忘的连接永久占用工作线程。 */
    ClientHandler(Socket socket, RequestDispatcher dispatcher, V2Dispatcher v2Dispatcher,
                  int handshakeTimeoutMillis, int idleTimeoutMillis) {
        this.socket = socket;
        this.dispatcher = dispatcher;
        this.v2Dispatcher = v2Dispatcher;
        this.handshakeTimeoutMillis = handshakeTimeoutMillis;
        this.idleTimeoutMillis = idleTimeoutMillis;
    }

    @Override
    public void run() {
        String remote = socket.getRemoteSocketAddress().toString();
        LOG.info("客户端连接: " + remote);

        try (Socket s = socket) {
            s.setSoTimeout(handshakeTimeoutMillis);
            try (ObjectOutputStream out = new ObjectOutputStream(s.getOutputStream())) {
                out.flush(); // 必须在构建 ObjectInputStream 前发送 header
                try (ObjectInputStream in = new ObjectInputStream(s.getInputStream())) {
                    s.setSoTimeout(idleTimeoutMillis);
                    while (!s.isClosed()) {
                        Object response;
                        boolean closeAfterResponse = false;
                        try {
                            Object obj = in.readObject();
                            response = obj instanceof Request ? dispatcher.dispatch((Request) obj, session)
                                    : Response.error(ErrorCode.VALIDATION, "请求格式错误");
                        } catch (OptionalDataException primitiveFrame) {
                            if (primitiveFrame.eof) break;
                            // readObject 遇到 writeInt 不消耗数据；由 v2 帧读取器继续读取。
                            int op = in.readInt();
                            int count = V2Dispatcher.payloadCount(op);
                            Object[] payload = new Object[Math.max(0, count)];
                            for (int i = 0; i < payload.length; i++) payload[i] = in.readObject();
                            response = v2Dispatcher.dispatch(op, payload);
                            closeAfterResponse = count < 0;
                        } catch (EOFException e) {
                            break; // 客户端正常关闭
                        }
                        // 长连接中避免缓存旧对象，也避免序列化句柄表无限增长。
                        out.reset();
                        out.writeObject(response);
                        out.flush();
                        if (closeAfterResponse) break; // 未知帧的参数长度不明，无法安全继续解析
                    }
                }
            }
        } catch (SocketTimeoutException e) {
            LOG.info("握手或读取超时，连接已关闭: " + remote + "；客户端可重新连接");
        } catch (StreamCorruptedException e) {
            String hint = e.getMessage() != null && e.getMessage().contains("47455420")
                    ? "收到 HTTP GET；此端口使用 Java Socket 协议，请通过 Swing v2 客户端连接"
                    : "对象流格式不正确，请检查客户端协议和共享类版本";
            LOG.warning(hint + ": " + remote);
        } catch (EOFException e) {
            LOG.fine("客户端在握手或请求未完成时关闭: " + remote);
        } catch (SocketException e) {
            LOG.info("客户端断开: " + remote + " (" + e.getMessage() + ")");
        } catch (Exception e) {
            LOG.log(Level.WARNING, "连接处理异常: " + remote, e);
        } finally {
            LOG.info("连接关闭: " + remote);
        }
    }
}
