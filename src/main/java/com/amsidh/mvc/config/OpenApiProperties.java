package com.amsidh.mvc.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "app.openapi")
public class OpenApiProperties {

    private String title = "DocMind Backend API";
    private String description = "Spring Boot AI Retrieval-Augmented Generation (RAG) backend.";
    private String version = "v1.0.0";
    private ContactProperties contact = new ContactProperties();
    private LicenseProperties license = new LicenseProperties();
    private List<ServerProperties> servers = new ArrayList<>();

    @Data
    public static class ContactProperties {
        private String name;
        private String email;
        private String url;
    }

    @Data
    public static class LicenseProperties {
        private String name;
        private String url;
    }

    @Data
    public static class ServerProperties {
        private String url;
        private String description;
    }

}
