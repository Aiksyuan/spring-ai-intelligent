package com.intelligent.ai.chat;

import cn.hutool.core.util.IdUtil;
import com.intelligent.ai.model.ModelRouter;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.MessageMapper;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class ChatService {

    private final ModelRouter modelRouter;
    private final MessageMapper messageMapper;
    private final RagRetrievalService ragRetrievalService;

    public ChatService(ModelRouter modelRouter, MessageMapper messageMapper,
                       RagRetrievalService ragRetrievalService) {
        this.modelRouter = modelRouter;
        this.messageMapper = messageMapper;
        this.ragRetrievalService = ragRetrievalService;
    }

    public Flux<ServerSentEvent<String>> stream(String provider, String model,
                                                Long conversationId, String content,
                                                Long userId, Long kbId,
                                                String systemPrompt) {
        return Flux.defer(() -> {
            insertMessage(conversationId, "user", content, null, false, null);

            StringBuilder full = new StringBuilder();
            long assistantId = IdUtil.getSnowflakeNextId();
            AtomicReference<ChatResponse> last = new AtomicReference<>();

            List<RagRetrievalService.SearchHit> hits =
                    kbId != null ? ragRetrievalService.search(kbId, userId, content) : List.of();

            String combinedSystem = buildCombinedSystem(systemPrompt, hits);
            String sourcesJson = hits.isEmpty() ? null : buildSourcesJson(hits);

            var spec = modelRouter.route(provider, model)
                    .prompt()
                    .user(content)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(conversationId)));
            if (combinedSystem != null) {
                spec = spec.system(combinedSystem);
            }

            Flux<ServerSentEvent<String>> body = spec
                    .stream()
                    .chatResponse()
                    .mapNotNull(resp -> {
                        last.set(resp);
                        String delta = resp.getResult() != null && resp.getResult().getOutput() != null
                                ? resp.getResult().getOutput().getText() : null;
                        if (delta == null || delta.isEmpty()) return null;
                        full.append(delta);
                        return sse(SseEvent.MESSAGE, delta);
                    });

            return body
                    .concatWith(Flux.defer(() -> {
                        String usageJson = usageJson(last.get());
                        insertMessage(conversationId, "assistant", full.toString(), usageJson, false, sourcesJson);
                        return Flux.just(sse(SseEvent.DONE, doneJson(assistantId, last.get(), sourcesJson)));
                    }))
                    .onErrorResume(err -> {
                        insertMessage(conversationId, "assistant", full.toString(), null, true, sourcesJson);
                        return Flux.just(sse(SseEvent.ERROR, errorJson(assistantId, err)));
                    });
        });
    }

    private static String buildCombinedSystem(String userSystem, List<RagRetrievalService.SearchHit> hits) {
        String citation = hits.isEmpty() ? null : buildCitationSystem(hits);
        if (userSystem != null && !userSystem.isBlank() && citation != null) {
            return userSystem.strip() + "\n\n" + citation;
        } else if (citation != null) {
            return citation;
        } else if (userSystem != null && !userSystem.isBlank()) {
            return userSystem.strip();
        }
        return null;
    }

    private static String buildCitationSystem(List<RagRetrievalService.SearchHit> hits) {
        StringBuilder sb = new StringBuilder(
                "以下是检索到的参考资料，请根据其内容回答用户问题，并在回答中用 [1]、[2] 等标注引用来源编号。" +
                "若资料中无相关信息，请直接说明。\n\n");
        for (int i = 0; i < hits.size(); i++) {
            sb.append("[").append(i + 1).append("] 文件名：").append(hits.get(i).filename()).append("\n");
            sb.append("内容：").append(hits.get(i).content()).append("\n\n");
        }
        return sb.toString().trim();
    }

    private static String buildSourcesJson(List<RagRetrievalService.SearchHit> hits) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) sb.append(",");
            String excerpt = hits.get(i).content();
            if (excerpt.length() > 200) excerpt = excerpt.substring(0, 200);
            sb.append("{\"index\":").append(i + 1)
              .append(",\"filename\":").append(jsonString(hits.get(i).filename()))
              .append(",\"excerpt\":").append(jsonString(excerpt))
              .append("}");
        }
        return sb.append("]").toString();
    }

    private void insertMessage(Long convId, String role, String content,
                               String usage, boolean interrupted, String sourcesJson) {
        Message m = new Message();
        m.setId(IdUtil.getSnowflakeNextId());
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setTokenUsage(usage);
        m.setInterrupted(interrupted);
        m.setSourcesJson(sourcesJson);
        messageMapper.insert(m);
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    private static String usageJson(ChatResponse resp) {
        if (resp == null || resp.getMetadata() == null || resp.getMetadata().getUsage() == null) return null;
        var u = resp.getMetadata().getUsage();
        return "{\"prompt\":" + u.getPromptTokens() + ",\"completion\":" + u.getCompletionTokens() + "}";
    }

    private static String doneJson(long messageId, ChatResponse resp, String sourcesJson) {
        String usage = usageJson(resp);
        String sources = sourcesJson != null ? ",\"sources\":" + sourcesJson : "";
        return "{\"messageId\":\"" + messageId + "\",\"usage\":" + (usage == null ? "null" : usage) + sources + "}";
    }

    private static String errorJson(long messageId, Throwable err) {
        String msg = "对话生成失败：" + (err.getMessage() == null ? err.getClass().getSimpleName() : err.getMessage());
        return "{\"messageId\":\"" + messageId + "\",\"error\":" + jsonString(msg) + "}";
    }

    private static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
