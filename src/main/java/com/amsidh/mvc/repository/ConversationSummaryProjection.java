package com.amsidh.mvc.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Projection representing summary metrics for a conversation.
 */
public interface ConversationSummaryProjection {

    UUID getConversationId();

    long getMessageCount();

    Instant getLastMessageAt();

    String getFirstUserMessage();
}
