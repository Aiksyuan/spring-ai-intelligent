package com.intelligent.ai.config;

import com.intelligent.ai.model.ModelRouter;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class AiCoreAutoConfigurationTest {

    @Test
    void registersRouterWhenProvidersConfigured() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AiCoreAutoConfiguration.class))
                .withUserConfiguration(TestChatMemoryConfig.class)
                .withPropertyValues(
                        "app.ai.providers[0].name=glm",
                        "app.ai.providers[0].base-url=https://open.bigmodel.cn/api/paas/v4",
                        "app.ai.providers[0].api-key=test",
                        "app.ai.providers[0].models[0].name=glm-5.1",
                        "app.ai.providers[0].models[0].vision=true"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(ModelRouter.class);
                    ModelRouter router = context.getBean(ModelRouter.class);
                    assertThat(router.listModels()).hasSize(1);
                    assertThat(router.route("glm", "glm-5.1")).isNotNull();
                });
    }

    @Configuration
    static class TestChatMemoryConfig {
        @Bean
        ChatMemory chatMemory() {
            return MessageWindowChatMemory.builder().build();
        }
    }
}
