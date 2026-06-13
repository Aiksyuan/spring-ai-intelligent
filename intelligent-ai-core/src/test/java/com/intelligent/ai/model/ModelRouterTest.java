package com.intelligent.ai.model;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelRouterTest {

    private ModelRouter router() {
        ModelProviderProperties p = new ModelProviderProperties();
        ModelProviderProperties.Provider glm = new ModelProviderProperties.Provider();
        glm.setName("glm");
        glm.setBaseUrl("https://open.bigmodel.cn/api/paas/v4");
        glm.setApiKey("k");
        ModelProviderProperties.ModelEntry e = new ModelProviderProperties.ModelEntry();
        e.setName("glm-5.1");
        glm.setModels(List.of(e));
        p.setProviders(List.of(glm));
        ModelProviderRegistry registry = new ModelProviderRegistry(p, MessageWindowChatMemory.builder().build());
        return new ModelRouter(registry);
    }

    @Test
    void routesToConfiguredModel() {
        ChatClient client = router().route("glm", "glm-5.1");
        assertThat(client).isNotNull();
    }

    @Test
    void unknownModelThrowsBadRequest() {
        assertThatThrownBy(() -> router().route("glm", "ghost-model"))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.BAD_REQUEST.getCode());
    }
}
