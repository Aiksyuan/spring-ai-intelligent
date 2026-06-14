package com.intelligent.ai.rag;

import io.milvus.client.MilvusServiceClient;
import io.milvus.param.ConnectParam;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.milvus.MilvusVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.JedisPooled;

@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class VectorStoreConfig {

    @Bean
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "redis", matchIfMissing = true)
    public VectorStore redisVectorStore(EmbeddingModel embeddingModel, RagProperties props) {
        JedisPooled jedis = new JedisPooled(props.getVectorStore().getHost(), props.getVectorStore().getPort());
        return RedisVectorStore.builder(jedis, embeddingModel)
                .indexName(props.getIndexName())
                .metadataFields(
                        MetadataField.tag("kbId"),
                        MetadataField.tag("docId"),
                        MetadataField.tag("userId"),
                        MetadataField.text("filename"))
                .initializeSchema(true)
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "milvus")
    public VectorStore milvusVectorStore(EmbeddingModel embeddingModel, RagProperties props) {
        ConnectParam connectParam = ConnectParam.newBuilder()
                .withHost(props.getVectorStore().getMilvusHost())
                .withPort(props.getVectorStore().getMilvusPort())
                .build();
        MilvusServiceClient milvusClient = new MilvusServiceClient(connectParam);
        return MilvusVectorStore.builder(milvusClient, embeddingModel)
                .collectionName(props.getVectorStore().getCollection())
                .initializeSchema(true)
                .build();
    }
}
