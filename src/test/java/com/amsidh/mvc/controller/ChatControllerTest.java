package com.amsidh.mvc.controller;

import com.amsidh.mvc.dto.chat.ChatMessageResponse;
import com.amsidh.mvc.dto.chat.ChatRequest;
import com.amsidh.mvc.dto.chat.ChatResponse;
import com.amsidh.mvc.dto.chat.ConversationSummaryResponse;
import com.amsidh.mvc.dto.chat.SourceCitation;
import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import com.amsidh.mvc.exception.ResourceNotFoundException;
import com.amsidh.mvc.entity.ChatRole;
import com.amsidh.mvc.service.ChatService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @Test
    @DisplayName("POST /chat/ask returns 200 with grounded answer and citations")
    void askRagSuccess() throws Exception {
        UUID conversationId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();

        ChatResponse response = ChatResponse.builder()
                .conversationId(conversationId)
                .messageId(messageId)
                .answer("DocMind stores vectors in pgvector.")
                .model("gpt-4o-mini")
                .sources(List.of(SourceCitation.builder()
                        .documentId(docId)
                        .chunkId("chunk-0")
                        .filename("architecture.pdf")
                        .snippet("Uses pgvector extension")
                        .score(0.91)
                        .build()))
                .timestamp(Instant.now())
                .build();

        when(chatService.askRag(any(ChatRequest.class))).thenReturn(response);

        mockMvc.perform(post("/chat/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Where are vectors stored?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/chat/ask"))
                .andExpect(jsonPath("$.traceId").exists())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.data.conversationId").value(conversationId.toString()))
                .andExpect(jsonPath("$.data.messageId").value(messageId.toString()))
                .andExpect(jsonPath("$.data.answer").value("DocMind stores vectors in pgvector."))
                .andExpect(jsonPath("$.data.model").value("gpt-4o-mini"))
                .andExpect(jsonPath("$.data.sources", hasSize(1)))
                .andExpect(jsonPath("$.data.sources[0].filename").value("architecture.pdf"));
    }

    @Test
    @DisplayName("POST /chat/ask returns 400 when message is blank")
    void askRagBlankMessageValidationError() throws Exception {
        mockMvc.perform(post("/chat/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("message"));
    }

    @Test
    @DisplayName("POST /chat/direct returns 200 with direct LLM response")
    void directChatSuccess() throws Exception {
        UUID conversationId = UUID.randomUUID();
        ChatResponse response = ChatResponse.builder()
                .conversationId(conversationId)
                .messageId(UUID.randomUUID())
                .answer("Hello from direct chat!")
                .model("gpt-4o-mini")
                .sources(List.of())
                .timestamp(Instant.now())
                .build();

        when(chatService.directChat(any(ChatRequest.class))).thenReturn(response);

        mockMvc.perform(post("/chat/direct")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Say hello\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.conversationId").value(conversationId.toString()))
                .andExpect(jsonPath("$.data.answer").value("Hello from direct chat!"))
                .andExpect(jsonPath("$.data.sources", hasSize(0)));
    }

    @Test
    @DisplayName("POST /chat/stream returns text/event-stream with metadata, token, and done events")
    void streamRagSse() throws Exception {
        Flux<ServerSentEvent<String>> sseFlux = Flux.just(
                ServerSentEvent.<String>builder().event("metadata").data("{\"conversationId\":\"c1\"}").build(),
                ServerSentEvent.<String>builder().event("token").data("Hello ").build(),
                ServerSentEvent.<String>builder().event("token").data("world").build(),
                ServerSentEvent.<String>builder().event("done").data("{\"conversationId\":\"c1\"}").build()
        );

        when(chatService.streamRag(any(ChatRequest.class))).thenReturn(sseFlux);

        MvcResult result = mockMvc.perform(post("/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"message\":\"Stream something\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(containsString("event:metadata")))
                .andExpect(content().string(containsString("event:token")))
                .andExpect(content().string(containsString("Hello ")))
                .andExpect(content().string(containsString("event:done")));
    }

    @Test
    @DisplayName("GET /chat/conversations returns 200 with paginated summaries")
    void listConversations() throws Exception {
        UUID conversationId = UUID.randomUUID();
        ConversationSummaryResponse summary = ConversationSummaryResponse.builder()
                .conversationId(conversationId)
                .titlePreview("Where are vectors stored?")
                .messageCount(4L)
                .lastMessageAt(Instant.now())
                .build();

        PageResponse<ConversationSummaryResponse> page = PageResponse.<ConversationSummaryResponse>builder()
                .content(List.of(summary))
                .page(0)
                .size(20)
                .totalElements(1)
                .totalPages(1)
                .first(true)
                .last(true)
                .build();

        when(chatService.listConversations(0, 20)).thenReturn(page);

        mockMvc.perform(get("/chat/conversations")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].conversationId").value(conversationId.toString()))
                .andExpect(jsonPath("$.data.content[0].messageCount").value(4));
    }

    @Test
    @DisplayName("GET /chat/conversations returns 400 when size exceeds 100")
    void listConversationsSizeExceedsMax() throws Exception {
        mockMvc.perform(get("/chat/conversations")
                        .param("page", "0")
                        .param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.path").value("/chat/conversations"))
                .andExpect(jsonPath("$.traceId").exists())
                .andExpect(jsonPath("$.error.fieldErrors", hasSize(1)));
    }

    @Test
    @DisplayName("GET /chat/conversations/{id} returns 200 with ordered messages")
    void getConversationFound() throws Exception {
        UUID conversationId = UUID.randomUUID();
        ChatMessageResponse msg = ChatMessageResponse.builder()
                .id(UUID.randomUUID())
                .conversationId(conversationId)
                .role(ChatRole.USER)
                .content("Hello")
                .sources(List.of())
                .createdAt(Instant.now())
                .build();

        when(chatService.getConversation(conversationId)).thenReturn(List.of(msg));

        mockMvc.perform(get("/chat/conversations/{id}", conversationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].role").value("USER"))
                .andExpect(jsonPath("$.data[0].content").value("Hello"));
    }

    @Test
    @DisplayName("GET /chat/conversations/{id} returns 404 when missing")
    void getConversationNotFound() throws Exception {
        UUID conversationId = UUID.randomUUID();
        when(chatService.getConversation(conversationId))
                .thenThrow(new ResourceNotFoundException("Conversation", conversationId));

        mockMvc.perform(get("/chat/conversations/{id}", conversationId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("DELETE /chat/conversations/{id} returns 200 when deleted")
    void deleteConversationFound() throws Exception {
        UUID conversationId = UUID.randomUUID();
        DeleteResponse response = DeleteResponse.builder()
                .id(conversationId)
                .deleted(true)
                .message("Conversation deleted")
                .build();

        when(chatService.deleteConversation(conversationId)).thenReturn(response);

        mockMvc.perform(delete("/chat/conversations/{id}", conversationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(conversationId.toString()))
                .andExpect(jsonPath("$.data.deleted").value(true));
    }

    @Test
    @DisplayName("DELETE /chat/conversations/{id} returns 404 when missing")
    void deleteConversationNotFound() throws Exception {
        UUID conversationId = UUID.randomUUID();
        when(chatService.deleteConversation(conversationId))
                .thenThrow(new ResourceNotFoundException("Conversation", conversationId));

        mockMvc.perform(delete("/chat/conversations/{id}", conversationId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("RESOURCE_NOT_FOUND"));
    }
}
