package com.ascent.server;

import com.ascent.common.dto.UserDTO;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** v2 会话跨 Socket 连接共享，成功的鉴权请求滑动续期两小时。 */
public final class TokenSessions {
    private static final Duration TTL = Duration.ofHours(2);
    private final Clock clock;
    private final Map<String, Entry> sessions = new HashMap<>();

    public TokenSessions() {
        this(Clock.systemUTC());
    }

    TokenSessions(Clock clock) {
        this.clock = clock;
    }

    /** 登录成功后发放不可预测的 token，并顺便回收已经过期的会话。 */
    public synchronized String issue(UserDTO user) {
        Instant now = clock.instant();
        sessions.values().removeIf(entry -> !entry.expiresAt.isAfter(now));
        String token = UUID.randomUUID().toString();
        sessions.put(token, new Entry(user, now.plus(TTL)));
        return token;
    }

    /** 仅验证，不自动续期，保证业务失败不会意外延长会话。同步保护跨连接并发访问。 */
    public synchronized UserDTO find(String token) {
        Entry entry = sessions.get(token);
        if (entry == null) return null;
        if (!entry.expiresAt.isAfter(clock.instant())) {
            sessions.remove(token);
            return null;
        }
        return entry.user;
    }

    /** 仅由已成功完成业务的鉴权请求调用；不为未知或已被清理的 token 创建新会话。 */
    public synchronized void renew(String token) {
        Entry entry = sessions.get(token);
        if (entry != null) entry.expiresAt = clock.instant().plus(TTL);
    }

    private static final class Entry {
        private final UserDTO user;
        private Instant expiresAt;

        private Entry(UserDTO user, Instant expiresAt) {
            this.user = user;
            this.expiresAt = expiresAt;
        }
    }
}
