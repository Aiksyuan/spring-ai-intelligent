package com.intelligent.domain.dto.kb;

import lombok.Data;

@Data
public class SearchHitVO {
    private String content;
    private String filename;
    private Double score;
}
