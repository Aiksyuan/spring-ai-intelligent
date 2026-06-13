package com.intelligent.server.filter;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.server.config.JwtProperties;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ATTR_AUTH = JwtAuthFilter.class.getName() + ".AUTH";
    private static final String ATTR_USER = JwtAuthFilter.class.getName() + ".USER";

    private final JwtProperties jwtProperties;

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        // async dispatch 仍需走此过滤器以恢复 SecurityContext
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            // 异步分发：从 request 属性恢复初次请求设置的认证信息
            Authentication savedAuth = (Authentication) request.getAttribute(ATTR_AUTH);
            UserContext.LoginUser savedUser = (UserContext.LoginUser) request.getAttribute(ATTR_USER);
            if (savedAuth != null) {
                SecurityContextHolder.getContext().setAuthentication(savedAuth);
            }
            if (savedUser != null) {
                UserContext.set(savedUser);
            }
            try {
                filterChain.doFilter(request, response);
            } finally {
                UserContext.clear();
            }
            return;
        }

        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            try {
                JwtUtil.TokenPayload payload =
                        JwtUtil.parse(header.substring(BEARER_PREFIX.length()), jwtProperties.getSecret());
                UserContext.LoginUser loginUser = new UserContext.LoginUser(payload.userId(), payload.username());
                UserContext.set(loginUser);
                var authentication =
                        new UsernamePasswordAuthenticationToken(payload.username(), null, List.of());
                SecurityContextHolder.getContext().setAuthentication(authentication);
                // 存入 request 属性供 async dispatch 恢复
                request.setAttribute(ATTR_AUTH, authentication);
                request.setAttribute(ATTR_USER, loginUser);
            } catch (Exception ignored) {
                // token 无效（含 JwtUtil 抛出的 BizException 及任何解析异常）则不设置认证，
                // 由 Security 的 entryPoint 统一返回 401，避免异常上抛变成 500
            }
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            UserContext.clear();
        }
    }
}
