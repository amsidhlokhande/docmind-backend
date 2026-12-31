package com.amsidh.mvc.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.util.List;

@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(OpenApiProperties.class)
public class OpenApiConfig {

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
