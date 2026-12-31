package com.amsidh.mvc.config;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures Spring AI client and text-splitting beans.
 */
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(AppProperties.class)
public class AiClientConfig {

    private final AppProperties appProperties;

    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder.build();
    }

    @Bean
    public TokenTextSplitter tokenTextSplitter() {
        AppProperties.RagProperties rag = appProperties.getRag();
        if (rag.getChunkSize() <= 0) {
            throw new IllegalArgumentException("app.rag.chunk-size must be greater than zero");
        }
        if (rag.getChunkOverlap() < 0) {
            throw new IllegalArgumentException("app.rag.chunk-overlap must not be negative");
        }
        if (rag.getChunkOverlap() >= rag.getChunkSize()) {
            throw new IllegalArgumentException("app.rag.chunk-overlap must be less than app.rag.chunk-size");
        }
        return TokenTextSplitter.builder()
                .withChunkSize(rag.getChunkSize())
                .withChunkOverlap(rag.getChunkOverlap())
                .build();
    }
}
