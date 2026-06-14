package com.intelligent.server.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 雪花 ID 为 64 位 Long，超过 JS Number.MAX_SAFE_INTEGER（2^53-1），浏览器 JSON.parse 丢精度。
 * 全局把 Long/long 序列化为 String，使 API 对 JS 客户端安全。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer longToStringCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule();
            module.addSerializer(Long.class, ToStringSerializer.instance);
            module.addSerializer(Long.TYPE, ToStringSerializer.instance);
            // 必须用 modulesToInstall（保留 findWellKnownModules=true，JavaTimeModule 仍自动注册）；
            // 用 modules() 会替换全部模块导致 LocalDateTime 序列化失败
            builder.modulesToInstall(module);
        };
    }
}
