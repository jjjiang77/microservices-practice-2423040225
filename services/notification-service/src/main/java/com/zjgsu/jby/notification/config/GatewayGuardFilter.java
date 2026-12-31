package com.zjgsu.jby.notification.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class GatewayGuardFilter extends OncePerRequestFilter {
    private static final Set<String> PUBLIC_GET = Set.of(
            "/actuator/health", "/actuator/info", "/actuator/prometheus");
    private final byte[] expected;

    public GatewayGuardFilter(@Value("${GATEWAY_INTERNAL_SECRET}") String secret) {
        if (secret.isBlank()) throw new IllegalArgumentException("网关内部密钥不能为空");
        expected = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) && PUBLIC_GET.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        String supplied = request.getHeader("X-Gateway-Secret");
        if (supplied == null || !MessageDigest.isEqual(expected, supplied.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        chain.doFilter(request, response);
    }
}
