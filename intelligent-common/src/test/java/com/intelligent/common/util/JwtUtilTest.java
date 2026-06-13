package com.intelligent.common.util;

import cn.hutool.core.codec.Base64;
import cn.hutool.jwt.JWT;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    private static final String SECRET = "test-secret-0123456789abcdef";

    @Test
    void createAndParseRoundTrip() {
        String token = JwtUtil.create(123L, "alice", SECRET, 60_000L);
        JwtUtil.TokenPayload payload = JwtUtil.parse(token, SECRET);
        assertThat(payload.userId()).isEqualTo(123L);
        assertThat(payload.username()).isEqualTo("alice");
    }

    @Test
    void expiredTokenShouldThrowUnauthorized() {
        String token = JwtUtil.create(123L, "alice", SECRET, -60_000L);
        assertThatThrownBy(() -> JwtUtil.parse(token, SECRET))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void wrongSecretShouldThrowUnauthorized() {
        String token = JwtUtil.create(123L, "alice", SECRET, 60_000L);
        assertThatThrownBy(() -> JwtUtil.parse(token, "another-secret"))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void garbageTokenShouldThrowUnauthorized() {
        assertThatThrownBy(() -> JwtUtil.parse("not-a-jwt", SECRET))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void algNoneTokenShouldThrowUnauthorized() {
        String header = Base64.encodeUrlSafe("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = Base64.encodeUrlSafe("{\"userId\":999,\"username\":\"hacker\"}");
        String noneToken = header + "." + payload + ".";
        assertThatThrownBy(() -> JwtUtil.parse(noneToken, SECRET))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void missingUserIdClaimShouldThrowUnauthorized() {
        String token = JWT.create()
                .setPayload("username", "alice")
                .setExpiresAt(new Date(System.currentTimeMillis() + 60_000L))
                .setKey(SECRET.getBytes(StandardCharsets.UTF_8))
                .sign();
        assertThatThrownBy(() -> JwtUtil.parse(token, SECRET))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.UNAUTHORIZED.getCode());
    }
}
