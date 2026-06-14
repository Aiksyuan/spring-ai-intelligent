package com.intelligent.domain.dto.kb;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateKbRequest {
    @NotBlank(message = "知识库名称不能为空")
    @Size(max = 64, message = "名称最长 64 字符")
    private String name;

    @Size(max = 255, message = "描述最长 255 字符")
    private String description;
}
