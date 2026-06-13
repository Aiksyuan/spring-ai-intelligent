package com.intelligent.server.controller;

import com.intelligent.ai.chat.ChatService;
import com.intelligent.common.context.UserContext;
import com.intelligent.domain.dto.chat.ChatRequest;
import com.intelligent.server.service.ConversationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final ConversationService conversationService;

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestBody @Valid ChatRequest req) {
        Long userId = UserContext.getUserId();
        // 校验会话归属（抛 BizException 则由全局处理；SSE 建立前抛出即返回普通错误响应）
        conversationService.verifyOwnership(req.getConversationId());
        return chatService.stream(req.getProvider(), req.getModel(),
                req.getConversationId(), req.getContent(), userId);
    }
}
