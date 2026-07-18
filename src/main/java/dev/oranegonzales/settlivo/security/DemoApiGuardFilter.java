package dev.oranegonzales.settlivo.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import dev.oranegonzales.settlivo.config.SecurityProperties;
import dev.oranegonzales.settlivo.config.SecurityProperties.AuthMode;
import dev.oranegonzales.settlivo.support.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class DemoApiGuardFilter extends OncePerRequestFilter {

    private static final String API_KEY_HEADER = "X-API-Key";
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final SecurityProperties properties;
    private final ObjectMapper objectMapper;
    private final Cache<String, RateWindow> writeWindows = Caffeine.newBuilder()
            .maximumSize(MAX_TRACKED_CLIENTS)
            .expireAfterAccess(Duration.ofMinutes(2))
            .build();

    public DemoApiGuardFilter(SecurityProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (properties.authMode() == AuthMode.API_KEY && !validApiKey(request.getHeader(API_KEY_HEADER))) {
            writeProblem(response, 401, "Unauthorized", "A valid X-API-Key header is required");
            return;
        }

        if (isWrite(request) && !allowWrite(request.getRemoteAddr())) {
            response.setHeader("Retry-After", "60");
            writeProblem(
                    response,
                    429,
                    "Write rate exceeded",
                    "The public sandbox write limit has been reached; retry in the next minute");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean validApiKey(String supplied) {
        if (supplied == null) {
            return false;
        }
        byte[] expected = properties.apiKey().getBytes(StandardCharsets.UTF_8);
        byte[] actual = supplied.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    private boolean allowWrite(String clientAddress) {
        long currentMinute = Instant.now().getEpochSecond() / 60;
        AtomicBoolean allowed = new AtomicBoolean();
        writeWindows.asMap().compute(clientAddress, (key, current) -> {
            if (current == null || current.minute() != currentMinute) {
                allowed.set(true);
                return new RateWindow(currentMinute, 1);
            }
            int nextCount = current.count() + 1;
            allowed.set(nextCount <= properties.writeLimitPerMinute());
            return new RateWindow(currentMinute, nextCount);
        });
        return allowed.get();
    }

    private boolean isWrite(HttpServletRequest request) {
        return switch (request.getMethod()) {
            case "POST", "PUT", "PATCH", "DELETE" -> true;
            default -> false;
        };
    }

    private void writeProblem(HttpServletResponse response, int status, String title, String detail)
            throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        problem.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), problem);
    }

    private record RateWindow(long minute, int count) {
    }
}
