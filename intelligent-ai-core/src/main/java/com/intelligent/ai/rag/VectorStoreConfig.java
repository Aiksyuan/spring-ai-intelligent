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
import org.springframework.context.annotation.Lazy;
import redis.clients.jedis.JedisPooled;

@Configuration
@Lazy // 向量库 bean 惰性化：启动不连 Redis/Milvus，首次 RAG 使用才连接建索引，
      // 使无 RAG 的全上下文测试与不依赖向量库的本地启动无需向量库服务在线
@EnableConfigurationProperties(RagProperties.class)
public class VectorStoreConfig {

    // JedisPooled / MilvusServiceClient 提为独立 @Bean，让 Spring 在容器关闭时调用其 close()，
    // 避免作为局部变量创建导致连接池/客户端泄漏。

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "redis", matchIfMissing = true)
    public JedisPooled jedisPooled(RagProperties props) {
        return new JedisPooled(props.getVectorStore().getHost(), props.getVectorStore().getPort());
    }

    @Bean
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "redis", matchIfMissing = true)
    public VectorStore redisVectorStore(JedisPooled jedisPooled, EmbeddingModel embeddingModel, RagProperties props) {
        return RedisVectorStore.builder(jedisPooled, embeddingModel)
                .indexName(props.getIndexName())
                .metadataFields(
                        MetadataField.tag("kbId"),
                        MetadataField.tag("docId"),
                        MetadataField.tag("userId"),
                        MetadataField.text("filename"))
                .initializeSchema(true)
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "milvus")
    public MilvusServiceClient milvusServiceClient(RagProperties props) {
        ConnectParam connectParam = ConnectParam.newBuilder()
                .withHost(props.getVectorStore().getMilvusHost())
                .withPort(props.getVectorStore().getMilvusPort())
                .build();
        return new MilvusServiceClient(connectParam);
    }

    @Bean
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "milvus")
    public VectorStore milvusVectorStore(MilvusServiceClient milvusClient, EmbeddingModel embeddingModel, RagProperties props) {
        return MilvusVectorStore.builder(milvusClient, embeddingModel)
                .collectionName(props.getVectorStore().getCollection())
                .initializeSchema(true)
                .build();
    }
}
