package com.intelligent.ai.model;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;

public class ModelRouter {

    private final ModelProviderRegistry registry;

    public ModelRouter(ModelProviderRegistry registry) {
        this.registry = registry;
    }

    public ChatClient route(String provider, String model) {
        ChatClient client = registry.getClient(provider, model);
        if (client == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的模型：" + provider + "/" + model);
        }
        return client;
    }

    public List<ModelInfo> listModels() {
        return registry.listModels();
    }
}
