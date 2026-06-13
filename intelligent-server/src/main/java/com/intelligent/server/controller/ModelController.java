package com.intelligent.server.controller;

import com.intelligent.ai.model.ModelInfo;
import com.intelligent.ai.model.ModelRouter;
import com.intelligent.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/models")
@RequiredArgsConstructor
public class ModelController {

    private final ModelRouter modelRouter;

    @GetMapping
    public Result<List<ModelInfo>> list() {
        return Result.ok(modelRouter.listModels());
    }
}
