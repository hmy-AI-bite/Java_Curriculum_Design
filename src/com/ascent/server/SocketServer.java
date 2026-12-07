package com.ascent.server;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * 监听和连接生命周期的所有者。一个长连接独占一个工作线程，因此不能用固定小线程池排队：
 * 排队连接连对象流头都收不到，会表现为客户端连接超时。
 * 此处按连接创建线程，上限 64；达到上限立即关闭新连接，不把 Socket 无限堆在队列中。
 */
public final class SocketServer implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(SocketServer.class.getName());
    private final ServerSocket listener;
    private final RequestDispatcher dispatcher;
    private final V2Dispatcher v2Dispatcher;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(0, 64, 60, TimeUnit.SECONDS,
            new SynchronousQueue<>(), new ThreadPoolExecutor.AbortPolicy());
    private final Set<Socket> connections = new HashSet<>();
    // 与 connections 共用同一把锁，避免关闭时遗漏刚 accept 的连接。
    private boolean closed;

    public SocketServer(int port, RequestDispatcher dispatcher, V2Dispatcher v2Dispatcher) throws IOException {
        this.dispatcher = dispatcher;
        this.v2Dispatcher = v2Dispatcher;
        listener = new ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"));
    }

    /** port=0 可由操作系统分配空闲端口，供与生产相同的连接流程做集成测试。 */
    public int getPort() {
        return listener.getLocalPort();
    }

    /** 阻塞接收，直到 close；正常关闭监听器不会向 main 抛出误导性的 SocketException。 */
    public void serve() throws IOException {
        while (!listener.isClosed()) {
            Socket socket;
            try {
                socket = listener.accept();
            } catch (SocketException e) {
                if (listener.isClosed()) return;
                throw e;
            }
            synchronized (connections) {
                if (closed) {
                    closeSocket(socket);
                    return;
                }
                connections.add(socket);
            }
            try {
                workers.execute(() -> {
                    try {
                        new ClientHandler(socket, dispatcher, v2Dispatcher).run();
                    } finally {
                        synchronized (connections) {
                            connections.remove(socket);
                        }
                    }
                });
            } catch (RejectedExecutionException e) {
                synchronized (connections) {
                    connections.remove(socket);
                    if (!closed) LOG.warning("连接数达到上限，新连接已关闭，请稍后重试");
                }
                closeSocket(socket);
            }
        }
    }

    /** interrupt 不会可靠中断 Socket.read；停服时必须显式关闭每个活动连接。可重复调用。 */
    @Override public void close() throws IOException {
        synchronized (connections) {
            if (closed) return;
            closed = true;
            try {
                listener.close();
            } finally {
                for (Socket socket : connections) closeSocket(socket);
                connections.clear();
                workers.shutdownNow();
            }
        }
    }

    private static void closeSocket(Socket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            LOG.fine("关闭连接失败: " + e.getMessage());
        }
    }
}
