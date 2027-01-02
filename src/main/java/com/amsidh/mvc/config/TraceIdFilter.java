package com.amsidh.mvc.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Ensures every HTTP request has a validated correlation {@code X-Trace-Id} echoed in response
 * headers, stored in SLF4J MDC, and exposed to {@code ApiResponse} and {@code GlobalExceptionHandler}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACE_ID_ATTR = TraceIdFilter.class.getName() + ".TRACE_ID";
    private static final String MDC_TRACE_ID_KEY = "traceId";
    private static final Pattern SAFE_TRACE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{1,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = resolveTraceId(request);
        request.setAttribute(TRACE_ID_ATTR, traceId);
        response.setHeader(TRACE_ID_HEADER, traceId);
        MDC.put(MDC_TRACE_ID_KEY, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_TRACE_ID_KEY);
        }
    }

    public static String resolveTraceId(HttpServletRequest request) {
        if (request != null) {
            Object existing = request.getAttribute(TRACE_ID_ATTR);
            if (existing instanceof String s && StringUtils.hasText(s)) {
                return s;
            }
            String headerValue = request.getHeader(TRACE_ID_HEADER);
            if (StringUtils.hasText(headerValue)) {
                String trimmed = headerValue.trim();
                if (SAFE_TRACE_ID_PATTERN.matcher(trimmed).matches()) {
                    return trimmed;
                }
            }
        }
        return UUID.randomUUID().toString();
    }

    public static String currentTraceId() {
        String mdc = MDC.get(MDC_TRACE_ID_KEY);
        if (StringUtils.hasText(mdc)) {
            return mdc;
        }
        HttpServletRequest req = currentRequest();
        return resolveTraceId(req);
    }

    public static String currentPath() {
        HttpServletRequest req = currentRequest();
        return req != null && req.getRequestURI() != null ? req.getRequestURI() : "";
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }
}
