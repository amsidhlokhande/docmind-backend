package com.amsidh.mvc.service;

import com.amsidh.mvc.dto.chat.ChatMessageResponse;
import com.amsidh.mvc.dto.chat.ChatRequest;
import com.amsidh.mvc.dto.chat.ChatResponse;
import com.amsidh.mvc.dto.chat.ConversationSummaryResponse;
import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

/**
 * Service contract for grounded RAG Q&amp;A, streaming SSE chat, direct LLM chat,
 * and persisted conversation history management.
 */
public interface ChatService {

    /**
     * Executes a Retrieval-Augmented Generation (RAG) question-answering turn
     * using vector similarity search and bounded conversation history.
     *
     * @param request chat request payload
     * @return generated answer with source citations and conversation metadata
     */
    ChatResponse askRag(ChatRequest request);

    /**
     * Streams a grounded RAG answer as Server-Sent Events (SSE).
     * Emits {@code metadata}, {@code token}, {@code done}, and {@code error} events.
     *
     * @param request chat request payload
     * @return reactive stream of SSE events
     */
    Flux<ServerSentEvent<String>> streamRag(ChatRequest request);

    /**
     * Executes a direct LLM chat turn without vector store retrieval,
     * preserving bounded conversation history and persistence.
     *
     * @param request chat request payload
     * @return generated answer without source citations
     */
    ChatResponse directChat(ChatRequest request);

    /**
     * Returns a paginated summary list of persisted conversations ordered by
     * most recent activity descending. Page size is capped at 100.
     *
     * @param page zero-based page index
     * @param size requested page size (capped to 1..100)
     * @return paginated conversation summaries
     */
    PageResponse<ConversationSummaryResponse> listConversations(int page, int size);

    /**
     * Returns all messages belonging to a conversation in chronological order.
     *
     * @param conversationId conversation identifier
     * @return ordered list of persisted chat messages
     */
    List<ChatMessageResponse> getConversation(UUID conversationId);

    /**
     * Deletes all persisted messages belonging to a conversation.
     *
     * @param conversationId conversation identifier
     * @return delete outcome summary
     */
    DeleteResponse deleteConversation(UUID conversationId);
}
