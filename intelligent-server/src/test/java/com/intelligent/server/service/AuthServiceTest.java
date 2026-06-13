package com.intelligent.server.service;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.domain.dto.auth.LoginRequest;
import com.intelligent.domain.dto.auth.LoginResponse;
import com.intelligent.domain.dto.auth.RegisterRequest;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import com.intelligent.server.config.JwtProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String SECRET = "test-secret-0123456789abcdef";

    @Mock
    UserMapper userMapper;

    PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    AuthService authService;

    @BeforeEach
    void setUp() {
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret(SECRET);
        jwtProperties.setExpireMinutes(60);
        authService = new AuthService(userMapper, passwordEncoder, jwtProperties);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void registerShouldEncodePasswordAndInsert() {
        when(userMapper.selectByUsername("alice")).thenReturn(null);

        RegisterRequest request = new RegisterRequest();
        request.setUsername("alice");
        request.setPassword("password123");
        authService.register(request);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getPassword()).isNotEqualTo("password123");
        assertThat(passwordEncoder.matches("password123", saved.getPassword())).isTrue();
        assertThat(saved.getNickname()).isEqualTo("alice");
        assertThat(saved.getStatus()).isEqualTo(1);
    }

    @Test
    void registerDuplicateUsernameShouldThrow() {
        when(userMapper.selectByUsername("alice")).thenReturn(new User());

        RegisterRequest request = new RegisterRequest();
        request.setUsername("alice");
        request.setPassword("password123");

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.USERNAME_EXISTS.getCode());
    }

    @Test
    void loginSuccessShouldReturnParseableToken() {
        User user = new User();
        user.setId(123L);
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("password123"));
        user.setStatus(1);
        when(userMapper.selectByUsername("alice")).thenReturn(user);

        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("password123");
        LoginResponse response = authService.login(request);

        JwtUtil.TokenPayload payload = JwtUtil.parse(response.token(), SECRET);
        assertThat(payload.userId()).isEqualTo(123L);
        assertThat(response.user().getUsername()).isEqualTo("alice");
    }

    @Test
    void loginWrongPasswordShouldThrow() {
        User user = new User();
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("password123"));
        user.setStatus(1);
        when(userMapper.selectByUsername("alice")).thenReturn(user);

        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("wrong");

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.LOGIN_FAILED.getCode());
    }

    @Test
    void loginUnknownUserShouldThrowSameError() {
        when(userMapper.selectByUsername("ghost")).thenReturn(null);

        LoginRequest request = new LoginRequest();
        request.setUsername("ghost");
        request.setPassword("whatever");

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.LOGIN_FAILED.getCode());
    }

    @Test
    void loginDisabledUserShouldThrowForbidden() {
        User user = new User();
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("password123"));
        user.setStatus(0);
        when(userMapper.selectByUsername("alice")).thenReturn(user);

        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("password123");

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.FORBIDDEN.getCode());
    }

    @Test
    void meShouldReturnCurrentUser() {
        User user = new User();
        user.setId(123L);
        user.setUsername("alice");
        when(userMapper.selectById(123L)).thenReturn(user);

        UserContext.set(new UserContext.LoginUser(123L, "alice"));
        assertThat(authService.me().getUsername()).isEqualTo("alice");
    }
}
