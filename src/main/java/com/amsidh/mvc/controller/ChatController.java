package com.amsidh.mvc.controller;

import com.amsidh.mvc.dto.chat.ChatMessageResponse;
import com.amsidh.mvc.dto.chat.ChatRequest;
import com.amsidh.mvc.dto.chat.ChatResponse;
import com.amsidh.mvc.dto.chat.ConversationSummaryResponse;
import com.amsidh.mvc.dto.common.ApiResponse;
import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import com.amsidh.mvc.service.ChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

/**
 * REST controller exposing RAG question-answering, SSE streaming chat, direct LLM chat,
 * and conversation history management endpoints.
 * All JSON endpoints wrap payloads in the unified {@link ApiResponse} envelope;
 * {@code POST /chat/stream} intentionally emits raw Server-Sent Events ({@code text/event-stream}).
 */
@Slf4j
@Validated
@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
@Tag(
        name = "AI Chat & RAG",
        description = "Grounded RAG question-answering, streaming SSE chat, direct LLM chat, and conversation history management"
)
public class ChatController {

    private final ChatService chatService;

    @PostMapping(
            value = "/ask",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @Operation(
            summary = "Ask a RAG-grounded question",
            description = "Retrieves relevant document chunks from pgvector, enforces prompt-injection-resistant grounding "
                    + "with bounded conversation history, generates an answer, persists both turns, and returns source citations."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Grounded answer generated successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request payload or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store retrieval or upstream AI service failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<ChatResponse>> askRag(@Valid @RequestBody ChatRequest request) {
        log.info("POST /chat/ask conversationId={}", request.getConversationId());
        return ResponseEntity.ok(ApiResponse.ok(chatService.askRag(request), "Answer generated successfully."));
    }

    @PostMapping(
            value = "/stream",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    @Operation(
            summary = "Stream a RAG-grounded answer via SSE",
            description = "Streams Server-Sent Events in order: 'metadata' (conversationId, model, sources), "
                    + "'token' chunks, and 'done' (conversationId, messageId, model) once persisted. "
                    + "Intentionally bypasses the JSON ApiResponse envelope because it produces text/event-stream. "
                    + "Runtime retrieval or LLM errors are emitted as an 'error' SSE event."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "SSE stream established",
                    content = @Content(
                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                            schema = @Schema(
                                    type = "string",
                                    example = "event:metadata\ndata:{\"conversationId\":\"11111111-2222-3333-4444-555555555555\",\"model\":\"llama3.2\",\"sources\":[]}\n\n"
                                            + "event:token\ndata:DocMind uses pgvector.\n\n"
                                            + "event:done\ndata:{\"conversationId\":\"11111111-2222-3333-4444-555555555555\",\"messageId\":\"7f8e9d0c-1a2b-3c4d-5e6f-708192a3b4c5\",\"model\":\"llama3.2\"}\n\n"
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request payload or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store retrieval or upstream AI service failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class)))
    })
    public Flux<ServerSentEvent<String>> streamRag(@Valid @RequestBody ChatRequest request) {
        log.info("POST /chat/stream conversationId={}", request.getConversationId());
        return chatService.streamRag(request);
    }

    @PostMapping(
            value = "/direct",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @Operation(
            summary = "Send a direct LLM chat message",
            description = "Sends the message directly to the configured LLM without vector store retrieval, "
                    + "while still keeping bounded conversation history and persisting both turns."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Assistant response generated successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request payload or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Upstream AI service failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<ChatResponse>> directChat(@Valid @RequestBody ChatRequest request) {
        log.info("POST /chat/direct conversationId={}", request.getConversationId());
        return ResponseEntity.ok(ApiResponse.ok(chatService.directChat(request), "Answer generated successfully."));
    }

    @GetMapping(value = "/conversations", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "List persisted conversations",
            description = "Returns a paginated list of conversation summaries ordered by most recent message timestamp descending. "
                    + "Page size must be between 1 and 100."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversation summaries retrieved successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid pagination parameters",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<PageResponse<ConversationSummaryResponse>>> listConversations(
            @Parameter(description = "Zero-based page index", example = "0")
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size (1-100)", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        log.info("GET /chat/conversations page={}, size={}", page, size);
        return ResponseEntity.ok(ApiResponse.ok(chatService.listConversations(page, size), "Conversations retrieved successfully."));
    }

    @GetMapping(value = "/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get conversation history",
            description = "Returns all persisted messages for the given conversation ID in chronological order, "
                    + "including any attached RAG source citations."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversation messages retrieved successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid conversation ID format",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Conversation not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<List<ChatMessageResponse>>> getConversation(
            @Parameter(description = "Conversation UUID", example = "11111111-2222-3333-4444-555555555555")
            @PathVariable UUID conversationId
    ) {
        log.info("GET /chat/conversations/{}", conversationId);
        return ResponseEntity.ok(ApiResponse.ok(chatService.getConversation(conversationId), "Conversation history retrieved successfully."));
    }

    @DeleteMapping(value = "/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Delete a conversation",
            description = "Deletes all persisted messages belonging to the specified conversation ID."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversation deleted successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid conversation ID format",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Conversation not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<DeleteResponse>> deleteConversation(
            @Parameter(description = "Conversation UUID", example = "11111111-2222-3333-4444-555555555555")
            @PathVariable UUID conversationId
    ) {
        log.info("DELETE /chat/conversations/{}", conversationId);
        return ResponseEntity.ok(ApiResponse.ok(chatService.deleteConversation(conversationId), "Conversation deleted successfully."));
    }
}
