package com.paperx.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paperx.common.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class InternalServiceTokenFilter extends OncePerRequestFilter {
    static final String HEADER = "X-PaperX-Internal-Token";

    private final byte[] expectedToken;
    private final ObjectMapper objectMapper;

    public InternalServiceTokenFilter(
            @Value("${paperx.internal-token}") String expectedToken,
            ObjectMapper objectMapper
    ) {
        if (expectedToken == null || expectedToken.isBlank()) {
            throw new IllegalArgumentException("paperx.internal-token must be configured.");
        }
        this.expectedToken = expectedToken.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/internal/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String supplied = request.getHeader(HEADER);
        if (supplied == null || !MessageDigest.isEqual(
                expectedToken,
                supplied.getBytes(StandardCharsets.UTF_8)
        )) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(
                    response.getWriter(),
                    new ApiError("AUTH_UNAUTHORIZED", "Invalid internal service token.")
            );
            return;
        }
        filterChain.doFilter(request, response);
    }
}
