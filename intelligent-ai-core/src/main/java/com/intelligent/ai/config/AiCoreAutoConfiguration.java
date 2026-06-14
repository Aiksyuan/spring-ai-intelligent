package com.intelligent.ai.config;

import com.intelligent.ai.model.ModelProviderProperties;
import com.intelligent.ai.model.ModelProviderRegistry;
import com.intelligent.ai.model.ModelRouter;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(ModelProviderProperties.class)
public class AiCoreAutoConfiguration {

    @Bean
    public ModelProviderRegistry modelProviderRegistry(ModelProviderProperties properties, ChatMemory chatMemory) {
        return new ModelProviderRegistry(properties, chatMemory);
    }

    @Bean
    public ModelRouter modelRouter(ModelProviderRegistry registry) {
        return new ModelRouter(registry);
    }
}
