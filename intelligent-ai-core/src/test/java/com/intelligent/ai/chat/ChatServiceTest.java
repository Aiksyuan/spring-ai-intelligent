package com.intelligent.ai.chat;

import com.intelligent.ai.model.ModelRouter;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    ModelRouter modelRouter;
    @Mock
    MessageMapper messageMapper;
    @Mock
    ChatModel chatModel;
    @Mock
    RagRetrievalService ragRetrievalService;

    private ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @Test
    void streamsMessageEventsThenDoneAndPersistsBothMessages() {
        // Pre-create ChatClient before any when() to avoid Mockito "stubbing inside thenReturn" issue
        // (ChatClient.create calls chatModel.getDefaultOptions() during construction)
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("你好"), chunk("，世界")));
        when(modelRouter.route("glm", "glm-5.1")).thenReturn(client);

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);

        Flux<ServerSentEvent<String>> flux =
                service.stream("glm", "glm-5.1", 500L, "在吗", 100L, null, null);

        List<ServerSentEvent<String>> events = flux.collectList().block();
        assertThat(events).isNotNull();
        assertThat(events).anyMatch(e -> SseEvent.MESSAGE.equals(e.event()) && "你好".equals(e.data()));
        assertThat(events).anyMatch(e -> SseEvent.MESSAGE.equals(e.event()) && "，世界".equals(e.data()));
        assertThat(events).anyMatch(e -> SseEvent.DONE.equals(e.event()));

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messageMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        List<Message> saved = captor.getAllValues();
        assertThat(saved).extracting(Message::getRole).containsExactly("user", "assistant");
        assertThat(saved.get(0).getContent()).isEqualTo("在吗");
        assertThat(saved.get(1).getContent()).isEqualTo("你好，世界");
        assertThat(saved.get(1).getInterrupted()).isFalse();
    }

    @Test
    void emitsErrorEventAndPersistsInterruptedOnStreamError() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("半截")).concatWith(Flux.error(new RuntimeException("上游超时"))));
        when(modelRouter.route("glm", "glm-5.1")).thenReturn(client);

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);

        Flux<ServerSentEvent<String>> flux =
                service.stream("glm", "glm-5.1", 501L, "问题", 100L, null, null);

        List<ServerSentEvent<String>> events = flux.collectList().block();
        assertThat(events).isNotNull();
        assertThat(events).anyMatch(e -> SseEvent.MESSAGE.equals(e.event()) && "半截".equals(e.data()));
        assertThat(events).anyMatch(e -> SseEvent.ERROR.equals(e.event()));

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messageMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        Message assistant = captor.getAllValues().get(1);
        assertThat(assistant.getRole()).isEqualTo("assistant");
        assertThat(assistant.getContent()).isEqualTo("半截");
        assertThat(assistant.getInterrupted()).isTrue();
    }
}
