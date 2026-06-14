package com.intelligent.domain.dto.kb;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class KbSearchRequest {
    @NotBlank(message = "查询内容不能为空")
    private String query;
    private Integer topK = 5;
}
