package com.ascent.server;

import com.ascent.common.Role;
import com.ascent.common.dto.UserDTO;
import org.junit.jupiter.api.Test;

import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

class TokenSessionsTest {
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-11-23T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration duration) { now = now.plus(duration); }
    }

    @Test void tokensAreDistinctAndExpireAtTwoHours() {
        MutableClock clock = new MutableClock();
        TokenSessions sessions = new TokenSessions(clock);
        UserDTO user = new UserDTO(1, "alice", Role.USER);
        String token = sessions.issue(user);
        assertNotEquals(token, sessions.issue(user));
        assertSame(user, sessions.find(token));
        assertNull(sessions.find("fake"));
        clock.advance(Duration.ofHours(2));
        assertNull(sessions.find(token));
    }

    @Test void successfulRequestsCanSlideExpiry() {
        MutableClock clock = new MutableClock();
        TokenSessions sessions = new TokenSessions(clock);
        String token = sessions.issue(new UserDTO(1, "alice", Role.USER));
        clock.advance(Duration.ofMinutes(119));
        sessions.renew(token);
        clock.advance(Duration.ofMinutes(119));
        assertNotNull(sessions.find(token));
        clock.advance(Duration.ofMinutes(1));
        assertNull(sessions.find(token));
    }
}
