package com.intelligent.ai.model;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ModelProviderRegistryTest {

    private ModelProviderProperties props() {
        ModelProviderProperties p = new ModelProviderProperties();
        ModelProviderProperties.Provider glm = new ModelProviderProperties.Provider();
        glm.setName("glm");
        glm.setBaseUrl("https://open.bigmodel.cn/api/paas/v4");
        glm.setApiKey("test-key");
        ModelProviderProperties.ModelEntry glm51 = new ModelProviderProperties.ModelEntry();
        glm51.setName("glm-5.1");
        glm51.setVision(true);
        glm51.setTools(true);
        glm.setModels(List.of(glm51));

        ModelProviderProperties.Provider minimax = new ModelProviderProperties.Provider();
        minimax.setName("minimax");
        minimax.setBaseUrl("https://api.minimaxi.com/v1");
        minimax.setApiKey("test-key-2");
        ModelProviderProperties.ModelEntry mm = new ModelProviderProperties.ModelEntry();
        mm.setName("minimax-3");
        minimax.setModels(List.of(mm));

        p.setProviders(List.of(glm, minimax));
        return p;
    }

    private ChatMemory chatMemory() {
        return MessageWindowChatMemory.builder().build();
    }

    @Test
    void buildsOneClientPerProviderModel() {
        ModelProviderRegistry registry = new ModelProviderRegistry(props(), chatMemory());
        assertThat(registry.getClient("glm", "glm-5.1")).isNotNull();
        assertThat(registry.getClient("minimax", "minimax-3")).isNotNull();
        assertThat(registry.getClient("glm", "not-exist")).isNull();
    }

    @Test
    void exposesModelInfoWithCapabilities() {
        ModelProviderRegistry registry = new ModelProviderRegistry(props(), chatMemory());
        List<ModelInfo> infos = registry.listModels();
        assertThat(infos).hasSize(2);
        ModelInfo glm = infos.stream().filter(i -> i.model().equals("glm-5.1")).findFirst().orElseThrow();
        assertThat(glm.provider()).isEqualTo("glm");
        assertThat(glm.vision()).isTrue();
        assertThat(glm.tools()).isTrue();
        ModelInfo mm = infos.stream().filter(i -> i.model().equals("minimax-3")).findFirst().orElseThrow();
        assertThat(mm.vision()).isFalse();
    }
}
