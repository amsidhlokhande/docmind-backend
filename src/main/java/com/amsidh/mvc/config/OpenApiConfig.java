package com.amsidh.mvc.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.ui.SwaggerIndexPageTransformer;
import org.springdoc.webmvc.ui.SwaggerIndexTransformer;
import org.springdoc.webmvc.ui.SwaggerWelcomeCommon;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.resource.ResourceTransformerChain;
import org.springframework.web.servlet.resource.TransformedResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(OpenApiProperties.class)
public class OpenApiConfig {

    /**
     * Explicit tag display order in OpenAPI docs and Swagger UI.
     */
    private static final List<String> TAG_ORDER = List.of(
            "Document Management",
            "AI Chat & RAG"
    );

    /**
     * Explicit lifecycle order of operations across both controllers.
     * Attached as {@code x-order} on each operation and consumed by Swagger UI's custom {@code operationsSorter}.
     */
    private static final List<String> OPERATION_ORDER = List.of(
            // Document lifecycle
            "POST /documents",
            "POST /documents/batch",
            "GET /documents",
            "GET /documents/{documentId}",
            "GET /documents/{documentId}/chunks",
            "POST /documents/search",
            "PATCH /documents/{documentId}/metadata",
            "POST /documents/{documentId}/reindex",
            "DELETE /documents/{documentId}/embeddings",
            "DELETE /documents/{documentId}",
            // Chat & RAG lifecycle
            "POST /chat/ask",
            "POST /chat/stream",
            "POST /chat/direct",
            "GET /chat/conversations",
            "GET /chat/conversations/{conversationId}",
            "DELETE /chat/conversations/{conversationId}"
    );

    private static final Map<String, Integer> OPERATION_ORDER_INDEX = buildOperationOrderIndex();

    private final OpenApiProperties openApiProperties;

    @Value("${server.port:8081}")
    private String serverPort;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    @Bean
    public OpenAPI docMindOpenAPI() {
        OpenAPI openAPI = new OpenAPI()
                .info(buildInfo())
                .servers(buildServers());

        // When Spring Security/JWT is added later, register a SecurityScheme on openAPI.components(...)
        // and add a matching SecurityRequirement here.
        return openAPI;
    }

    @Bean
    public OpenApiCustomizer lifecycleOrderCustomizer() {
        return openApi -> {
            reorderTags(openApi);
            annotateAndReorderPaths(openApi);
        };
    }

    @Bean
    @ConditionalOnProperty(name = "springdoc.swagger-ui.enabled", havingValue = "true", matchIfMissing = true)
    public SwaggerIndexTransformer lifecycleSwaggerIndexTransformer(
            SwaggerUiConfigProperties swaggerUiConfigProperties,
            SwaggerUiOAuthProperties swaggerUiOAuthProperties,
            SwaggerWelcomeCommon swaggerWelcomeCommon,
            ObjectMapperProvider objectMapperProvider
    ) {
        return new SwaggerIndexPageTransformer(
                swaggerUiConfigProperties,
                swaggerUiOAuthProperties,
                swaggerWelcomeCommon,
                objectMapperProvider
        ) {
            @Override
            public Resource transform(HttpServletRequest request,
                                      Resource resource,
                                      ResourceTransformerChain transformerChain) throws IOException {
                Resource transformed = super.transform(request, resource, transformerChain);
                if (resource.getURL().toString().endsWith("swagger-initializer.js")) {
                    try (InputStream is = transformed.getInputStream()) {
                        String script = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                        String updated = injectLifecycleSorters(script);
                        return new TransformedResource(transformed, updated.getBytes(StandardCharsets.UTF_8));
                    }
                }
                return transformed;
            }
        };
    }

    private void reorderTags(OpenAPI openApi) {
        List<Tag> existingTags = openApi.getTags();
        if (existingTags == null || existingTags.isEmpty()) {
            return;
        }
        List<Tag> sorted = new ArrayList<>(existingTags);
        sorted.sort(Comparator
                .comparingInt((Tag tag) -> tagRank(tag.getName()))
                .thenComparing(tag -> tag.getName() == null ? "" : tag.getName()));
        openApi.setTags(sorted);
    }

    private void annotateAndReorderPaths(OpenAPI openApi) {
        Paths existingPaths = openApi.getPaths();
        if (existingPaths == null || existingPaths.isEmpty()) {
            return;
        }

        // Annotate every operation with its explicit x-order rank
        existingPaths.forEach((path, pathItem) ->
                pathItem.readOperationsMap().forEach((method, operation) ->
                        applyOperationOrder(method.name(), path, operation)));

        // Rebuild Paths in LinkedHashMap order so /v3/api-docs JSON also reflects lifecycle ordering
        List<Map.Entry<String, PathItem>> entries = new ArrayList<>(existingPaths.entrySet());
        entries.sort(Comparator
                .comparingInt((Map.Entry<String, PathItem> e) -> minPathRank(e.getKey(), e.getValue()))
                .thenComparing(Map.Entry::getKey));

        Paths orderedPaths = new Paths();
        for (Map.Entry<String, PathItem> entry : entries) {
            orderedPaths.addPathItem(entry.getKey(), entry.getValue());
        }
        if (existingPaths.getExtensions() != null) {
            existingPaths.getExtensions().forEach(orderedPaths::addExtension);
        }
        openApi.setPaths(orderedPaths);
    }

    private void applyOperationOrder(String httpMethod, String path, Operation operation) {
        Integer rank = OPERATION_ORDER_INDEX.get(httpMethod + " " + path);
        if (rank != null) {
            operation.addExtension("x-order", rank);
        }
    }

    private int minPathRank(String path, PathItem pathItem) {
        return pathItem.readOperationsMap().keySet().stream()
                .mapToInt(method -> OPERATION_ORDER_INDEX.getOrDefault(method.name() + " " + path, Integer.MAX_VALUE))
                .min()
                .orElse(Integer.MAX_VALUE);
    }

    private int tagRank(String tagName) {
        int idx = TAG_ORDER.indexOf(tagName);
        return idx >= 0 ? idx : Integer.MAX_VALUE;
    }

    private String injectLifecycleSorters(String script) {
        String marker = "SwaggerUIBundle({";
        if (!script.contains(marker) || script.contains("operationsSorter:")) {
            return script;
        }
        String tagOrderJs = TAG_ORDER.stream()
                .map(tag -> "\"" + tag.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .collect(Collectors.joining(", "));
        String sorters = """
                SwaggerUIBundle({
                    tagsSorter: function(a, b) {
                      const order = [%s];
                      const ai = order.indexOf(a);
                      const bi = order.indexOf(b);
                      if (ai === -1 && bi === -1) return a.localeCompare(b);
                      if (ai === -1) return 1;
                      if (bi === -1) return -1;
                      return ai - bi;
                    },
                    operationsSorter: function(a, b) {
                      const ao = a.getIn(["operation", "x-order"]);
                      const bo = b.getIn(["operation", "x-order"]);
                      const aRank = typeof ao === "number" ? ao : Number.MAX_SAFE_INTEGER;
                      const bRank = typeof bo === "number" ? bo : Number.MAX_SAFE_INTEGER;
                      if (aRank !== bRank) return aRank - bRank;
                      const methodDiff = (a.get("method") || "").localeCompare(b.get("method") || "");
                      return methodDiff !== 0 ? methodDiff : (a.get("path") || "").localeCompare(b.get("path") || "");
                    },""".formatted(tagOrderJs);
        return script.replaceFirst("SwaggerUIBundle\\(\\{", java.util.regex.Matcher.quoteReplacement(sorters));
    }

    private static Map<String, Integer> buildOperationOrderIndex() {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < OPERATION_ORDER.size(); i++) {
            map.put(OPERATION_ORDER.get(i), i + 1);
        }
        return Map.copyOf(map);
    }

    private Info buildInfo() {
        Info info = new Info()
                .title(openApiProperties.getTitle())
                .description(openApiProperties.getDescription())
                .version(openApiProperties.getVersion());

        Contact contact = buildContact(openApiProperties.getContact());
        if (contact != null) {
            info.contact(contact);
        }

        License license = buildLicense(openApiProperties.getLicense());
        if (license != null) {
            info.license(license);
        }

        return info;
    }

    private Contact buildContact(OpenApiProperties.ContactProperties props) {
        if (props == null || (!StringUtils.hasText(props.getName())
                && !StringUtils.hasText(props.getEmail())
                && !StringUtils.hasText(props.getUrl()))) {
            return null;
        }
        Contact contact = new Contact();
        if (StringUtils.hasText(props.getName())) {
            contact.name(props.getName());
        }
        if (StringUtils.hasText(props.getEmail())) {
            contact.email(props.getEmail());
        }
        if (StringUtils.hasText(props.getUrl())) {
            contact.url(props.getUrl());
        }
        return contact;
    }

    private License buildLicense(OpenApiProperties.LicenseProperties props) {
        if (props == null || !StringUtils.hasText(props.getName())) {
            return null;
        }
        License license = new License().name(props.getName());
        if (StringUtils.hasText(props.getUrl())) {
            license.url(props.getUrl());
        }
        return license;
    }

    private List<Server> buildServers() {
        List<OpenApiProperties.ServerProperties> configuredServers = openApiProperties.getServers();
        if (configuredServers == null || configuredServers.isEmpty()) {
            return List.of(new Server()
                    .url("http://localhost:" + serverPort + contextPath)
                    .description("Local Development Server"));
        }
        return configuredServers.stream()
                .filter(s -> s != null && StringUtils.hasText(s.getUrl()))
                .map(s -> new Server()
                        .url(s.getUrl())
                        .description(s.getDescription()))
                .toList();
    }

}
