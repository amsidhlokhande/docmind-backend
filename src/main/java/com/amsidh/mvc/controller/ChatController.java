package com.amsidh.mvc.controller;

import com.amsidh.mvc.dto.chat.ChatMessageResponse;
import com.amsidh.mvc.dto.chat.ChatRequest;
import com.amsidh.mvc.dto.chat.ChatResponse;
import com.amsidh.mvc.dto.chat.ConversationSummaryResponse;
import com.amsidh.mvc.dto.common.ApiErrorResponse;
import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import com.amsidh.mvc.service.ChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
            @ApiResponse(
                    responseCode = "200",
                    description = "Grounded answer generated successfully",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ChatResponse.class))
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid request payload or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "502",
                    description = "Vector store retrieval or upstream AI service failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            )
    })
    public ResponseEntity<ChatResponse> askRag(@Valid @RequestBody ChatRequest request) {
        log.info("POST /chat/ask conversationId={}", request.getConversationId());
        return ResponseEntity.ok(chatService.askRag(request));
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
                    + "Runtime retrieval or LLM errors are emitted as an 'error' SSE event."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "SSE stream established",
                    content = @Content(
                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                            schema = @Schema(
                                    type = "string",
                                    example = "event:metadata\ndata:{\"conversationId\":\"11111111-2222-3333-4444-555555555555\",\"model\":\"gpt-4o-mini\",\"sources\":[]}\n\n"
                                            + "event:token\ndata:DocMind uses pgvector.\n\n"
                                            + "event:done\ndata:{\"conversationId\":\"11111111-2222-3333-4444-555555555555\",\"messageId\":\"7f8e9d0c-1a2b-3c4d-5e6f-708192a3b4c5\",\"model\":\"gpt-4o-mini\"}\n\n"
                            )
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid request payload or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "502",
                    description = "Vector store retrieval or upstream AI service failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            )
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
            @ApiResponse(
                    responseCode = "200",
                    description = "Assistant response generated successfully",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ChatResponse.class))
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid request payload or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "502",
                    description = "Upstream AI service failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            )
    })
    public ResponseEntity<ChatResponse> directChat(@Valid @RequestBody ChatRequest request) {
        log.info("POST /chat/direct conversationId={}", request.getConversationId());
        return ResponseEntity.ok(chatService.directChat(request));
    }

    @GetMapping(value = "/conversations", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "List persisted conversations",
            description = "Returns a paginated list of conversation summaries ordered by most recent message timestamp descending. "
                    + "Page size must be between 1 and 100."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Conversation summaries retrieved successfully",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PageResponse.class))
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid pagination parameters",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            )
    })
    public ResponseEntity<PageResponse<ConversationSummaryResponse>> listConversations(
            @Parameter(description = "Zero-based page index", example = "0")
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size (1-100)", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        log.info("GET /chat/conversations page={}, size={}", page, size);
        return ResponseEntity.ok(chatService.listConversations(page, size));
    }

    @GetMapping(value = "/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get conversation history",
            description = "Returns all persisted messages for the given conversation ID in chronological order, "
                    + "including any attached RAG source citations."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Conversation messages retrieved successfully",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            array = @ArraySchema(schema = @Schema(implementation = ChatMessageResponse.class))
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid conversation ID format",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Conversation not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            )
    })
    public ResponseEntity<List<ChatMessageResponse>> getConversation(
            @Parameter(description = "Conversation UUID", example = "11111111-2222-3333-4444-555555555555")
            @PathVariable UUID conversationId
    ) {
        log.info("GET /chat/conversations/{}", conversationId);
        return ResponseEntity.ok(chatService.getConversation(conversationId));
    }

    @DeleteMapping(value = "/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Delete a conversation",
            description = "Deletes all persisted messages belonging to the specified conversation ID."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Conversation deleted successfully",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DeleteResponse.class))
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid conversation ID format",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Conversation not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected internal server error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))
            )
    })
    public ResponseEntity<DeleteResponse> deleteConversation(
            @Parameter(description = "Conversation UUID", example = "11111111-2222-3333-4444-555555555555")
            @PathVariable UUID conversationId
    ) {
        log.info("DELETE /chat/conversations/{}", conversationId);
        return ResponseEntity.ok(chatService.deleteConversation(conversationId));
    }
}
