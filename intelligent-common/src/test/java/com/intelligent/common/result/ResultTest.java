package com.intelligent.common.result;

import com.intelligent.common.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResultTest {

    @Test
    void okShouldCarryDataAndSuccessCode() {
        Result<String> result = Result.ok("hello");
        assertThat(result.getCode()).isEqualTo(ErrorCode.SUCCESS.getCode());
        assertThat(result.getData()).isEqualTo("hello");
    }

    @Test
    void failShouldCarryErrorCodeAndMessage() {
        Result<Void> result = Result.fail(ErrorCode.USERNAME_EXISTS);
        assertThat(result.getCode()).isEqualTo(ErrorCode.USERNAME_EXISTS.getCode());
        assertThat(result.getMessage()).isEqualTo(ErrorCode.USERNAME_EXISTS.getMessage());
    }

    @Test
    void bizExceptionShouldExposeCodeAndMessage() {
        BizException e = new BizException(ErrorCode.LOGIN_FAILED);
        assertThat(e.getCode()).isEqualTo(ErrorCode.LOGIN_FAILED.getCode());
        assertThat(e.getMessage()).isEqualTo(ErrorCode.LOGIN_FAILED.getMessage());

        BizException custom = new BizException(ErrorCode.FORBIDDEN, "账号已禁用");
        assertThat(custom.getMessage()).isEqualTo("账号已禁用");
    }
}
