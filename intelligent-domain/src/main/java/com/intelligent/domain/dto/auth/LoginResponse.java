package com.intelligent.domain.dto.auth;

public record LoginResponse(String token, UserVO user) {
}
