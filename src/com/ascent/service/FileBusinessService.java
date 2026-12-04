package com.ascent.service;

import com.ascent.common.AppException;
import com.ascent.common.ErrorCode;
import com.ascent.common.Role;
import com.ascent.dao.UserRecord;
import com.ascent.store.FileStore;
import com.ascent.store.StoreState;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 新业务共用文件事务边界；身份必须取自会话，并再次核对文件内角色。 */
abstract class FileBusinessService {
    protected final FileStore store;
    FileBusinessService(FileStore store) { this.store = store; }
    protected <T> T run(boolean write, FileStore.Change<T> operation) throws AppException {
        try { return write ? store.transact(operation) : store.inspect(operation); }
        catch (IOException e) { throw new AppException(ErrorCode.SERVER_ERROR, "数据文件访问失败，请稍后重试", e); }
        catch (ArithmeticException e) { throw new AppException(ErrorCode.VALIDATION, "数量或金额超出范围", e); }
    }
    protected static UserRecord actor(StoreState state, long userId) throws AppException {
        UserRecord user = state.getUsers().get(userId);
        if (user == null) throw new AppException(ErrorCode.FORBIDDEN, "请先登录");
        return user;
    }
    protected static void admin(StoreState state, long userId) throws AppException {
        if (actor(state, userId).getRole() != Role.ADMIN) throw new AppException(ErrorCode.FORBIDDEN, "仅管理员可执行此操作");
    }
    protected static String text(String value, int max, String label) throws AppException {
        if (value == null || value.trim().isEmpty() || value.trim().length() > max)
            throw new AppException(ErrorCode.VALIDATION, label + "不能为空且最多 " + max + " 字");
        return value.trim();
    }
    protected static AppException missing(String label) { return new AppException(ErrorCode.NOT_FOUND, label + "不存在"); }
    protected static AppException invalid(String message) { return new AppException(ErrorCode.VALIDATION, message); }
    protected static String now() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")); }
}
