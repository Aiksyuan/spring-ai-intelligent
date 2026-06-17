package com.intelligent.ai.model;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按配置为每个 provider:model 构建一个带记忆 advisor 的 ChatClient。
 * 仅支持 OpenAI 兼容 provider；后续接入 DashScope/Ollama 时在此扩展构建分支。
 */
public class ModelProviderRegistry {

    private final Map<String, ChatClient> clients = new LinkedHashMap<>();
    private final List<ModelInfo> models = new ArrayList<>();

    public ModelProviderRegistry(ModelProviderProperties properties, ChatMemory chatMemory) {
        for (ModelProviderProperties.Provider provider : properties.getProviders()) {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(provider.getBaseUrl())
                    .apiKey(provider.getApiKey())
                    .completionsPath("/chat/completions")
                    .build();
            for (ModelProviderProperties.ModelEntry entry : provider.getModels()) {
                OpenAiChatModel chatModel = OpenAiChatModel.builder()
                        .openAiApi(api)
                        .defaultOptions(OpenAiChatOptions.builder().model(entry.getName()).build())
                        .build();
                ChatClient client = ChatClient.builder(chatModel)
                        .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                        .build();
                clients.put(key(provider.getName(), entry.getName()), client);
                models.add(new ModelInfo(provider.getName(), entry.getName(),
                        entry.isVision(), entry.isTools()));
            }
        }
    }

    public ChatClient getClient(String provider, String model) {
        return clients.get(key(provider, model));
    }

    public List<ModelInfo> listModels() {
        return List.copyOf(models);
    }

    private static String key(String provider, String model) {
        return provider + ":" + model;
    }
}
