package com.ascent.store;

import com.ascent.common.AppException;
import java.io.*;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

/**
 * 纯 Java 文件持久化。每次修改重新读入快照，成功后原子替换整份文件。
 * 线程锁和文件锁防止不同对象/进程同时覆盖；异常时丢弃本次修改，旧文件不变。
 */
public class FileStore {
    private static final ConcurrentMap<Path, Object> MONITORS = new ConcurrentHashMap<>();
    private final Path path;
    public FileStore(String file) throws IOException {
        if (file == null || file.trim().isEmpty()) throw new IllegalArgumentException("store.path 不能为空");
        Path absolute = Paths.get(file).toAbsolutePath().normalize();
        Files.createDirectories(absolute.getParent());
        path = absolute.getParent().toRealPath().resolve(absolute.getFileName());
        if (Files.isSymbolicLink(path)) throw new IOException("数据文件不能是符号链接");
    }
    public Path getPath() { return path; }
    @FunctionalInterface
    public interface Change<T> {
        T apply(StoreState state) throws IOException, AppException;
    }
    /** 返回不可变记录或集合副本，不要向外暴露可修改的 StoreState。 */
    public <T> T read(Function<StoreState, T> query) throws IOException {
        try { return access(query::apply, false); }
        catch (AppException impossible) { throw new AssertionError(impossible); }
    }
    /** 带业务校验的只读查询；不写盘，也不修改备份。 */
    public <T> T inspect(Change<T> query) throws IOException, AppException { return access(query, false); }
    /** 回调、校验或写盘失败均不发布修改；整份文件替换成功才向客户端报告成功。 */
    public <T> T transact(Change<T> change) throws IOException, AppException { return access(change, true); }
    private <T> T access(Change<T> operation, boolean write) throws IOException, AppException {
        synchronized (MONITORS.computeIfAbsent(path, ignored -> new Object())) {
            Path lockPath = path.resolveSibling(path.getFileName() + ".lock");
            try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock ignored = channel.lock()) {
                StoreState state = load();
                T result = operation.apply(state);
                if (write) { state.validate(); save(state); }
                return result;
            }
        }
    }
    private StoreState load() throws IOException {
        if (!Files.exists(path)) return new StoreState();
        try (ObjectInputStream in = new ObjectInputStream(Files.newInputStream(path))) {
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(
                    "maxdepth=32;maxrefs=200000;maxarray=100000;com.ascent.store.*;com.ascent.dao.UserRecord;"
                            + "com.ascent.common.dto.*;com.ascent.common.Role;java.base/*;!*"));
            Object value = in.readObject();
            if (!(value instanceof StoreState)) throw new IOException("数据文件类型不正确");
            StoreState state = (StoreState) value;
            state.validate();
            return state;
        } catch (ClassNotFoundException | RuntimeException e) {
            throw new IOException("数据文件无法读取，请保留原文件并检查备份", e);
        }
    }
    private void save(StoreState state) throws IOException {
        Path temporary = Files.createTempFile(path.getParent(), "ascent-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE);
                 ObjectOutputStream out = new ObjectOutputStream(Channels.newOutputStream(channel))) {
                out.writeObject(state); out.flush(); channel.force(true);
            }
            // 留存上一次完整快照供人工恢复；文件损坏时绝不自动清空或覆盖原件。
            if (Files.exists(path)) Files.copy(path, path.resolveSibling(path.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            replace(temporary);
        } finally { Files.deleteIfExists(temporary); }
    }
    /** 不支持原子替换就报错，不降级成可能写一半的覆盖；此边界也用于模拟写盘故障。 */
    protected void replace(Path temporary) throws IOException {
        Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
