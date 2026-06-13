package com.intelligent.common.context;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;

public class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public record LoginUser(Long userId, String username) {
    }

    public static void set(LoginUser loginUser) {
        HOLDER.set(loginUser);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static Long getUserId() {
        LoginUser loginUser = HOLDER.get();
        if (loginUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return loginUser.userId();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
