package com.intelligent.domain.dto.chat;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class FeedbackRequest {

    /** 1=赞，-1=踩 */
    @NotNull(message = "value 不能为空")
    private Integer value;
}
