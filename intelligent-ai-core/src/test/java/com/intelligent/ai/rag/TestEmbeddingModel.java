package com.intelligent.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.List;

/** 测试用：把文本哈希成固定维度的确定性向量，避免依赖真实 embedding API。 */
public class TestEmbeddingModel implements EmbeddingModel {

    private static final int DIM = 384;

    @Override
    public float[] embed(Document document) {
        return embedText(document.getText());
    }

    public float[] embedText(String text) {
        float[] v = new float[DIM];
        int h = text == null ? 0 : text.hashCode();
        for (int i = 0; i < DIM; i++) {
            v[i] = (float) Math.sin((h % 1000) * 0.001 + i);
        }
        return v;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        List<String> inputs = request.getInstructions();
        for (int i = 0; i < inputs.size(); i++) {
            out.add(new Embedding(embedText(inputs.get(i)), i));
        }
        return new EmbeddingResponse(out);
    }

    @Override
    public int dimensions() {
        return DIM;
    }
}
