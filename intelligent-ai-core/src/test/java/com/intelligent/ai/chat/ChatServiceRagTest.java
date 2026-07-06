package com.intelligent.ai.chat;

import com.intelligent.ai.model.ModelRouter;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceRagTest {

    @Mock ModelRouter modelRouter;
    @Mock MessageMapper messageMapper;
    @Mock RagRetrievalService ragRetrievalService;
    @Mock ChatModel chatModel;

    private ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @Test
    void callsSearchWhenKbIdPresent() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("答案")));
        when(modelRouter.route(any(), any())).thenReturn(client);
        when(ragRetrievalService.search(eq(50L), eq(100L), anyString()))
                .thenReturn(List.of(new RagRetrievalService.SearchHit("内容片段", "file.pdf", 0.9)));

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        List<ServerSentEvent<String>> events =
                service.stream("glm", "glm-5.1", 500L, "问题", 100L, 50L, null).collectList().block();

        verify(ragRetrievalService).search(50L, 100L, "问题");
        assertThat(events).anyMatch(e -> SseEvent.DONE.equals(e.event())
                && e.data() != null && e.data().contains("sources"));
    }

    @Test
    void noSearchWhenKbIdNull() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("答案")));
        when(modelRouter.route(any(), any())).thenReturn(client);

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        service.stream("glm", "glm-5.1", 501L, "问题", 100L, null, null).collectList().block();

        verify(ragRetrievalService, never()).search(any(), any(), any());
    }

    @Test
    void emptySearchResults_noCitationInDone() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("不知道")));
        when(modelRouter.route(any(), any())).thenReturn(client);
        when(ragRetrievalService.search(any(), any(), any())).thenReturn(List.of());

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        List<ServerSentEvent<String>> events =
                service.stream("glm", "glm-5.1", 502L, "问题", 100L, 50L, null).collectList().block();

        assertThat(events).anyMatch(e -> SseEvent.DONE.equals(e.event())
                && e.data() != null && !e.data().contains("sources"));
    }
}
