package com.intelligent.server.filter;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.util.JwtUtil;
import com.intelligent.server.config.JwtProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtProperties jwtProperties;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            try {
                JwtUtil.TokenPayload payload =
                        JwtUtil.parse(header.substring(BEARER_PREFIX.length()), jwtProperties.getSecret());
                UserContext.set(new UserContext.LoginUser(payload.userId(), payload.username()));
                var authentication =
                        new UsernamePasswordAuthenticationToken(payload.username(), null, List.of());
                SecurityContextHolder.getContext().setAuthentication(authentication);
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
