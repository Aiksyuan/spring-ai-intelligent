package com.intelligent.server.controller;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.user.UserSettingsRequest;
import com.intelligent.domain.dto.user.UserSettingsVO;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserSettingsController {

    private final UserMapper userMapper;

    @GetMapping("/settings")
    public Result<UserSettingsVO> getSettings() {
        User user = userMapper.selectById(UserContext.getUserId());
        UserSettingsVO vo = new UserSettingsVO();
        vo.setSystemPrompt(user != null ? user.getSystemPrompt() : null);
        return Result.ok(vo);
    }

    @PutMapping("/settings")
    public Result<Void> saveSettings(@RequestBody UserSettingsRequest req) {
        userMapper.updateSystemPrompt(UserContext.getUserId(), req.getSystemPrompt());
        return Result.ok();
    }
}
