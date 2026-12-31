package com.amsidh.mvc.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

import java.util.Arrays;
import java.util.List;

/**
 * Strongly typed application properties bound from prefix {@code app}.
 */
@Data
@Validated
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    @Valid
    private RagProperties rag = new RagProperties();

    @Valid
    private CorsProperties cors = new CorsProperties();

    @Data
    public static class RagProperties {

        @Min(50)
        @Max(4000)
        private int chunkSize = 500;

        @Min(0)
        @Max(1000)
        private int chunkOverlap = 50;

        @Min(1)
        @Max(50)
        private int topK = 5;

        @DecimalMin("0.0")
        @DecimalMax("1.0")
        private double similarityThreshold = 0.0;

        @AssertTrue(message = "app.rag.chunk-overlap must be less than app.rag.chunk-size")
        public boolean isChunkOverlapValid() {
            return chunkOverlap < chunkSize;
        }
    }

    @Data
    public static class CorsProperties {

        private String allowedOrigins = "*";

        private String allowedMethods = "GET,POST,PUT,PATCH,DELETE,OPTIONS";

        private String allowedHeaders = "*";

        private boolean allowCredentials = false;

        @Min(0)
        private long maxAgeSeconds = 3600L;

        public List<String> getAllowedOriginsList() {
            return parseCsv(allowedOrigins);
        }

        public List<String> getAllowedMethodsList() {
            return parseCsv(allowedMethods);
        }

        public List<String> getAllowedHeadersList() {
            return parseCsv(allowedHeaders);
        }

        private static List<String> parseCsv(String raw) {
            if (!StringUtils.hasText(raw)) {
                return List.of();
            }
            return Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .distinct()
                    .toList();
        }
    }
}
