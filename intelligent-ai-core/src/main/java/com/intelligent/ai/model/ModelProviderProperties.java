package com.intelligent.ai.model;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "app.ai")
public class ModelProviderProperties {

    private List<Provider> providers = new ArrayList<>();

    @Data
    public static class Provider {
        private String name;
        private String baseUrl;
        @ToString.Exclude
        private String apiKey;
        private List<ModelEntry> models = new ArrayList<>();
    }

    @Data
    public static class ModelEntry {
        private String name;
        private boolean vision = false;
        private boolean tools = false;
    }
}
