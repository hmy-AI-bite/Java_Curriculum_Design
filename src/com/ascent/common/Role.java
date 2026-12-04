package com.ascent.common;

/**
 * 用户角色。
 *
 * <p>提示：角色只在服务端判断，客户端传上来的 role 一律不可信。
 * 角色随文件快照保存，DTO 使用枚举，避免魔法值。</p>
 */
public enum Role {
    USER,
    ADMIN
}
