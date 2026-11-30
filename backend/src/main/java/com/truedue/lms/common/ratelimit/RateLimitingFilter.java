package com.truedue.lms.common.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.ApiError;
import com.truedue.lms.common.ratelimit.InMemoryRateLimiterService.RateLimitDecision;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces in-memory Bucket4j rate limits on login and repayment submission endpoints.
 */
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String REGISTER_PATH = "/api/auth/register";
    private static final Pattern REPAYMENT_PATH_PATTERN =
            Pattern.compile("^/api/loan-accounts/\\d+/repayments$");

    private final InMemoryRateLimiterService rateLimiterService;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    public RateLimitingFilter(
            InMemoryRateLimiterService rateLimiterService,
            RateLimitProperties properties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this(rateLimiterService, properties, objectMapper, clock, null);
    }

    public RateLimitingFilter(
            InMemoryRateLimiterService rateLimiterService,
            RateLimitProperties properties,
            ObjectMapper objectMapper,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.rateLimiterService = rateLimiterService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.meterRegistry = meterRegistry;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = resolvePath(request);
        RateLimitDecision decision = evaluateLimit(request, path);
        if (decision == null) {
            filterChain.doFilter(request, response);
            return;
        }

        if (decision.allowed()) {
            response.setHeader("X-Rate-Limit-Remaining", String.valueOf(decision.remainingTokens()));
            filterChain.doFilter(request, response);
            return;
        }

        writeTooManyRequests(request, response, path, decision.retryAfterSeconds());
    }

    private RateLimitDecision evaluateLimit(HttpServletRequest request, String path) {
        if (LOGIN_PATH.equals(path) || REGISTER_PATH.equals(path)) {
            String bucketPrefix = REGISTER_PATH.equals(path) ? "register:" : "login:";
            String key = bucketPrefix + resolveClientIp(request);
            return rateLimiterService.tryConsume(
                    key,
                    properties.loginCapacity(),
                    properties.loginRefillPeriod()
            );
        }
        if (REPAYMENT_PATH_PATTERN.matcher(path).matches()) {
            String callerKey = resolveAuthenticatedSubjectKey(request);
            return rateLimiterService.tryConsume(
                    "repayment:" + callerKey,
                    properties.repaymentCapacity(),
                    properties.repaymentRefillPeriod()
            );
        }
        return null;
    }

    private String resolvePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private String resolveAuthenticatedSubjectKey(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthPrincipal principal) {
            return "user:" + principal.userId();
        }
        return "ip:" + resolveClientIp(request);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr != null && !remoteAddr.isBlank() ? remoteAddr : "unknown";
    }

    private void writeTooManyRequests(
            HttpServletRequest request,
            HttpServletResponse response,
            String path,
            long retryAfterSeconds
    ) throws IOException {
        if (meterRegistry != null) {
            String endpointGroup = REPAYMENT_PATH_PATTERN.matcher(path).matches() ? "repayment" : "auth";
            meterRegistry.counter("truedue.rate_limit.rejected.total", "endpoint", endpointGroup).increment();
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        ApiError body = new ApiError(
                Instant.now(clock),
                HttpStatus.TOO_MANY_REQUESTS.value(),
                HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                "RATE_LIMIT_EXCEEDED",
                "Rate limit exceeded; retry after " + retryAfterSeconds + " seconds",
                request.getRequestURI(),
                null
        );
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
