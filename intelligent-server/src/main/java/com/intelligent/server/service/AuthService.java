package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.domain.dto.auth.LoginRequest;
import com.intelligent.domain.dto.auth.LoginResponse;
import com.intelligent.domain.dto.auth.RegisterRequest;
import com.intelligent.domain.dto.auth.UserVO;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import com.intelligent.server.config.JwtProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtProperties jwtProperties;

    public void register(RegisterRequest request) {
        if (userMapper.selectByUsername(request.getUsername()) != null) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }
        User user = new User();
        user.setId(IdUtil.getSnowflakeNextId());
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNickname(StrUtil.blankToDefault(request.getNickname(), request.getUsername()));
        user.setStatus(1);
        userMapper.insert(user);
    }

    public LoginResponse login(LoginRequest request) {
        User user = userMapper.selectByUsername(request.getUsername());
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BizException(ErrorCode.LOGIN_FAILED);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已禁用");
        }
        String token = JwtUtil.create(user.getId(), user.getUsername(),
                jwtProperties.getSecret(), jwtProperties.getExpireMinutes() * 60_000L);
        return new LoginResponse(token, UserVO.from(user));
    }

    public UserVO me() {
        User user = userMapper.selectById(UserContext.getUserId());
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return UserVO.from(user);
    }
}
