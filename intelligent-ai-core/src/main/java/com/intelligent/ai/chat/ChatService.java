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
                                                Long userId, Long kbId) {
        // 整体包进 defer，使落库等副作用在订阅时（而非装配时）执行，且按订阅隔离累积状态
        return Flux.defer(() -> {
            // 1. 落库 user 消息
            insertMessage(conversationId, "user", content, null, false);

            StringBuilder full = new StringBuilder();
            long assistantId = IdUtil.getSnowflakeNextId();
            AtomicReference<ChatResponse> last = new AtomicReference<>();

            var spec = modelRouter.route(provider, model)
                    .prompt()
                    .user(content)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(conversationId)));
            if (kbId != null) {
                spec = spec.advisors(ragRetrievalService.buildKbAdvisor(kbId, userId));
            }

            Flux<ServerSentEvent<String>> body = spec
                    .stream()
                    .chatResponse()
                    .mapNotNull(resp -> {
                        last.set(resp);
                        String delta = resp.getResult() != null && resp.getResult().getOutput() != null
                                ? resp.getResult().getOutput().getText() : null;
                        if (delta == null || delta.isEmpty()) {
                            return null;
                        }
                        full.append(delta);
                        return sse(SseEvent.MESSAGE, delta);
                    });

            return body
                    .concatWith(Flux.defer(() -> {
                        String usageJson = usageJson(last.get());
                        insertAssistant(assistantId, conversationId, full.toString(), usageJson, false);
                        return Flux.just(sse(SseEvent.DONE, doneJson(assistantId, last.get())));
                    }))
                    .onErrorResume(err -> {
                        insertAssistant(assistantId, conversationId, full.toString(), null, true);
                        return Flux.just(sse(SseEvent.ERROR, errorJson(assistantId, err)));
                    });
        });
    }

    private void insertMessage(Long convId, String role, String content, String usage, boolean interrupted) {
        Message m = new Message();
        m.setId(IdUtil.getSnowflakeNextId());
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setTokenUsage(usage);
        m.setInterrupted(interrupted);
        messageMapper.insert(m);
    }

    private void insertAssistant(long id, Long convId, String content, String usage, boolean interrupted) {
        Message m = new Message();
        m.setId(id);
        m.setConversationId(convId);
        m.setRole("assistant");
        m.setContent(content);
        m.setTokenUsage(usage);
        m.setInterrupted(interrupted);
        messageMapper.insert(m);
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    private static String usageJson(ChatResponse resp) {
        if (resp == null || resp.getMetadata() == null || resp.getMetadata().getUsage() == null) {
            return null;
        }
        var u = resp.getMetadata().getUsage();
        return "{\"prompt\":" + u.getPromptTokens() + ",\"completion\":" + u.getCompletionTokens() + "}";
    }

    private static String doneJson(long messageId, ChatResponse resp) {
        String usage = usageJson(resp);
        return "{\"messageId\":\"" + messageId + "\",\"usage\":" + (usage == null ? "null" : usage) + "}";
    }

    private static String errorJson(long messageId, Throwable err) {
        String msg = "对话生成失败：" + (err.getMessage() == null ? err.getClass().getSimpleName() : err.getMessage());
        return "{\"messageId\":\"" + messageId + "\",\"error\":" + jsonString(msg) + "}";
    }

    private static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
