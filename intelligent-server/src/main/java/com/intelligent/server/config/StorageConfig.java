package com.intelligent.server.config;

import com.intelligent.ai.rag.FileStorage;
import com.intelligent.ai.rag.LocalFileStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration
@EnableAsync
public class StorageConfig {
    @Bean
    public FileStorage fileStorage(@Value("${app.storage.local-dir:./data/uploads}") String dir) {
        return new LocalFileStorage(dir);
    }
}
