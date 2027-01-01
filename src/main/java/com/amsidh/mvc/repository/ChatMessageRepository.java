package com.amsidh.mvc.repository;

import com.amsidh.mvc.entity.ChatMessageEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ChatMessageEntity}.
 */
@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, UUID> {

    List<ChatMessageEntity> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);

    /**
     * Fetches the most recent messages for a conversation in descending timestamp order.
     * Callers typically reverse the returned list to restore chronological order.
     */
    List<ChatMessageEntity> findByConversationIdOrderByCreatedAtDesc(UUID conversationId, Pageable pageable);

    boolean existsByConversationId(UUID conversationId);

    long deleteByConversationId(UUID conversationId);

    /**
     * Returns paginated conversation summaries ordered by most recent message timestamp descending.
     */
    @Query(
            value = """
                    SELECT m.conversation_id AS "conversationId",
                           COUNT(m.id) AS "messageCount",
                           MAX(m.created_at) AS "lastMessageAt",
                           (SELECT SUBSTRING(u.content, 1, 120)
                            FROM chat_messages u
                            WHERE u.conversation_id = m.conversation_id
                              AND u.role = 'USER'
                            ORDER BY u.created_at ASC, u.id ASC
                            LIMIT 1) AS "firstUserMessage"
                    FROM chat_messages m
                    GROUP BY m.conversation_id
                    ORDER BY MAX(m.created_at) DESC
                    """,
            countQuery = "SELECT COUNT(DISTINCT conversation_id) FROM chat_messages",
            nativeQuery = true
    )
    Page<ConversationSummaryProjection> findConversationSummaries(Pageable pageable);
}
