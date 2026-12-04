package com.ascent.dao;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.Role;
import com.ascent.store.FileStore;
import java.io.IOException;
import java.util.Optional;

/** 用户文件访问；用户名去重和新增记录在同一个加锁修改中完成。 */
public final class UserDao {
    private final FileStore store;
    public UserDao(FileStore store) { this.store = store; }
    public Optional<UserRecord> findByUsername(String username) throws IOException {
        return store.read(state -> state.getUsers().values().stream()
                .filter(user -> user.getUsername().equals(username)).findFirst());
    }
    public boolean exists(String username) throws IOException { return findByUsername(username).isPresent(); }
    public long insert(String username, String hash, String salt, Role role) throws IOException, AppException {
        return store.transact(state -> {
            if (state.getUsers().values().stream().anyMatch(user -> user.getUsername().equals(username)))
                throw new AppException(ErrorCode.VALIDATION, "用户名已存在");
            long id = state.nextUserId();
            state.getUsers().put(id, new UserRecord(id, username, hash, salt, role));
            return id;
        });
    }
    public long count() throws IOException { return store.read(state -> (long) state.getUsers().size()); }
}
