package com.memoriumm.security;

import com.memoriumm.services.RateLimitService;

import io.github.bucket4j.ConsumptionProbe;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitService rateLimitService;
    private final ClientIpResolver clientIpResolver;

    public RateLimitFilter(
            RateLimitService rateLimitService,
            ClientIpResolver clientIpResolver
    ) {
        this.rateLimitService = rateLimitService;
        this.clientIpResolver = clientIpResolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String path = request.getServletPath();
        String method = request.getMethod();

        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        boolean authenticated =
                authentication instanceof JwtAuthenticationToken
                        && authentication.isAuthenticated();

        try {

            RateLimitPolicy publicPolicy =
                    resolvePublicPolicy(method, path);

            if (publicPolicy != null) {

                Optional<String> clientIp =
                        clientIpResolver.resolve(request);

                if (clientIp.isEmpty()) {

                    writeError(
                            response,
                            HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                            RateLimitService.RETRY_AFTER_SECONDS,
                            "Client IP unavailable. Please try again later."
                    );

                    return;
                }

                if (!allow(
                        response,
                        publicPolicy,
                        clientIp.get()
                )) {
                    return;
                }
            }

            if (authenticated
                    && authentication instanceof JwtAuthenticationToken jwt) {

                String userID = jwt.getToken().getSubject();

                RateLimitPolicy generalPolicy =
                        new RateLimitPolicy(
                                "general",
                                120,
                                Duration.ofMinutes(1)
                        );

                if (!allow(response, generalPolicy, userID)) {
                    return;
                }

                RateLimitPolicy specificPolicy =
                        resolveAuthenticatedPolicy(method, path);

                if (specificPolicy != null
                        && !allow(response, specificPolicy, userID)) {
                    return;
                }
            }

        } catch (RateLimitService.StoreUnavailableException exception) {

            boolean readOnly =
                    "GET".equals(method) || "HEAD".equals(method);

            if (!authenticated || !readOnly) {

                serviceUnavailable(response);

                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private RateLimitPolicy resolvePublicPolicy(
            String method,
            String path
    ) {

        if (!"POST".equals(method)) {
            return null;
        }

        return switch (path) {

            case "/users/auth/login" ->
                    new RateLimitPolicy(
                            "login", 5, Duration.ofMinutes(1)
                    );

            case "/users/auth/signup" ->
                    new RateLimitPolicy(
                            "signup", 3, Duration.ofMinutes(1)
                    );

            case "/users/auth/verify-email" ->
                    new RateLimitPolicy(
                            "verify-email", 10, Duration.ofMinutes(1)
                    );

            case "/users/auth/resend-verification" ->
                    new RateLimitPolicy(
                            "resend-verification", 3, Duration.ofMinutes(15)
                    );

            case "/users/auth/forgot-password" ->
                    new RateLimitPolicy(
                            "forgot-password", 3, Duration.ofMinutes(15)
                    );

            case "/users/auth/reset-password" ->
                    new RateLimitPolicy(
                            "reset-password", 5, Duration.ofMinutes(1)
                    );

            default -> null;
        };
    }

    private RateLimitPolicy resolveAuthenticatedPolicy(
            String method,
            String path
    ) {

        if ("POST".equals(method)
                && "/memories/publish".equals(path)) {

            return new RateLimitPolicy(
                    "publish-memory",
                    10,
                    Duration.ofMinutes(1)
            );
        }

        if ("POST".equals(method)
                && path.matches("/comments/publish/[^/]+")) {

            return new RateLimitPolicy(
                    "publish-comment",
                    20,
                    Duration.ofMinutes(1)
            );
        }

        if ("GET".equals(method)
                && "/users/search".equals(path)) {

            return new RateLimitPolicy(
                    "search-users",
                    30,
                    Duration.ofMinutes(1)
            );
        }

        if ("POST".equals(method)
                && "/tags/register".equals(path)) {

            return new RateLimitPolicy(
                    "register-tag",
                    10,
                    Duration.ofMinutes(1)
            );
        }

        if ("PATCH".equals(method)
                && path.matches("/tags/update/[^/]+")) {

            return new RateLimitPolicy(
                    "update-tag",
                    20,
                    Duration.ofMinutes(1)
            );
        }

        if ("DELETE".equals(method)
                && path.matches("/tags/delete/[^/]+")) {

            return new RateLimitPolicy(
                    "delete-tag",
                    20,
                    Duration.ofMinutes(1)
            );
        }

        return null;
    }

    private boolean allow(
            HttpServletResponse response,
            RateLimitPolicy policy,
            String identifier
    ) throws IOException {

        ConsumptionProbe probe = rateLimitService.tryConsume(
                policy.operation(),
                identifier,
                policy.capacity(),
                policy.duration()
        );

        if (probe.isConsumed()) {
            return true;
        }

        long retryAfter = Math.max(
                1,
                (long) Math.ceil(
                        (double) probe.getNanosToWaitForRefill()
                                / TimeUnit.SECONDS.toNanos(1)
                )
        );

        writeError(
                response,
                429,
                retryAfter,
                "Too many requests. Please try again later."
        );

        return false;
    }

    private void serviceUnavailable(
            HttpServletResponse response
    ) throws IOException {

        writeError(
                response,
                HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                RateLimitService.RETRY_AFTER_SECONDS,
                "Service temporarily unavailable. Please try again later."
        );
    }

    private void writeError(
            HttpServletResponse response,
            int status,
            long retryAfter,
            String message
    ) throws IOException {

        response.setStatus(status);

        response.setHeader(
                HttpHeaders.RETRY_AFTER,
                Long.toString(retryAfter)
        );

        response.setHeader(
                HttpHeaders.CACHE_CONTROL,
                "no-store"
        );

        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        response.getWriter().write(
                """
                {"message":"%s"}
                """.formatted(message)
        );
    }

    private record RateLimitPolicy(
            String operation,
            long capacity,
            Duration duration
    ) {
    }
}