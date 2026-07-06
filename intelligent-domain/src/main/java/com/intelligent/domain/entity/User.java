package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/** 用户（t_user）：登录账号与身份信息。 */
@Data
public class User {

    private Long id;

    /** 登录名，唯一 */
    private String username;

    /** BCrypt 加密后的密码哈希 */
    private String password;

    /** 显示名，注册时缺省取 username */
    private String nickname;

    /** 账号状态：1 正常，非 1 禁用（登录被拒） */
    private Integer status;

    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;

    private String systemPrompt;
}
