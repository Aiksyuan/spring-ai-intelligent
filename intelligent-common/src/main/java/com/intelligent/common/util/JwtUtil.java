package com.intelligent.common.util;

import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTHeader;
import cn.hutool.jwt.JWTUtil;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;

import java.nio.charset.StandardCharsets;
import java.util.Date;

public class JwtUtil {

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_USERNAME = "username";
    private static final String ALLOWED_ALG = "HS256";

    private JwtUtil() {
    }

    public record TokenPayload(Long userId, String username) {
    }

    public static String create(Long userId, String username, String secret, long ttlMillis) {
        return JWT.create()
                .setPayload(CLAIM_USER_ID, userId)
                .setPayload(CLAIM_USERNAME, username)
                .setExpiresAt(new Date(System.currentTimeMillis() + ttlMillis))
                .setKey(secret.getBytes(StandardCharsets.UTF_8))
                .sign();
    }

    public static TokenPayload parse(String token, String secret) {
        try {
            JWT jwt = JWTUtil.parseToken(token).setKey(secret.getBytes(StandardCharsets.UTF_8));
            Object alg = jwt.getHeader(JWTHeader.ALGORITHM);
            if (!ALLOWED_ALG.equalsIgnoreCase(alg == null ? null : alg.toString())) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            if (!jwt.validate(0)) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            Long userId = Long.valueOf(jwt.getPayload(CLAIM_USER_ID).toString());
            String username = (String) jwt.getPayload(CLAIM_USERNAME);
            return new TokenPayload(userId, username);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }
}
