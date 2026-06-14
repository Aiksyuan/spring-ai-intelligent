package com.intelligent.ai.chat;

import com.intelligent.ai.model.ModelRouter;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChatServiceRagTest {

    @Mock ModelRouter modelRouter;
    @Mock MessageMapper messageMapper;
    @Mock RagRetrievalService ragRetrievalService;
    @Mock ChatModel chatModel;
    @Mock QuestionAnswerAdvisor qaAdvisor;

    @Test
    void buildsKbAdvisorWhenKbIdPresent() {
        // Create ChatClient before when() to avoid Mockito "stubbing inside thenReturn" issue
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("答"))))));
        when(modelRouter.route(any(), any())).thenReturn(client);
        when(ragRetrievalService.buildKbAdvisor(eq(50L), eq(100L))).thenReturn(qaAdvisor);
        // qaAdvisor.before() must return the request (not null) so the advisor chain can proceed
        when(qaAdvisor.before(any(ChatClientRequest.class), any(AdvisorChain.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(qaAdvisor.after(any(ChatClientResponse.class), any(AdvisorChain.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(qaAdvisor.adviseStream(any(ChatClientRequest.class), any(StreamAdvisorChain.class)))
                .thenAnswer(inv -> ((StreamAdvisorChain) inv.getArgument(1)).nextStream(inv.getArgument(0)));

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        Flux<ServerSentEvent<String>> flux = service.stream("glm", "glm-5.1", 500L, "问题", 100L, 50L);
        flux.collectList().block();

        verify(ragRetrievalService).buildKbAdvisor(50L, 100L);
    }

    @Test
    void noKbAdvisorWhenKbIdNull() {
        // Create ChatClient before when() to avoid Mockito "stubbing inside thenReturn" issue
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("答"))))));
        when(modelRouter.route(any(), any())).thenReturn(client);

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        service.stream("glm", "glm-5.1", 501L, "问题", 100L, null).collectList().block();

        verify(ragRetrievalService, never()).buildKbAdvisor(any(), any());
    }
}
