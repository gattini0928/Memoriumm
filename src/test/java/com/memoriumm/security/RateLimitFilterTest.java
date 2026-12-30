package com.memoriumm.security;

import com.memoriumm.services.RateLimitService;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RateLimitFilterTest {

    private static final String IP = "192.0.2.10";
    private static final String USER_ID = "123e4567-e89b-12d3-a456-426614174000";
    private static final Duration MINUTE = Duration.ofMinutes(1);

    private RateLimitService service;
    private RateLimitFilter filter;
    private MockHttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        service = mock(RateLimitService.class);
        filter = new RateLimitFilter(service, new ClientIpResolver("direct"));
        response = new MockHttpServletResponse();
        chain = mock(FilterChain.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setRemoteAddr(IP);
        return request;
    }

    private void authenticate() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(USER_ID)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of()));
    }

    private void allowAll() {
        ConsumptionProbe probe = mock(ConsumptionProbe.class);
        when(probe.isConsumed()).thenReturn(true);
        when(service.tryConsume(anyString(), anyString(), anyLong(), any(Duration.class)))
                .thenReturn(probe);
    }

    private ConsumptionProbe denied(long nanos) {
        ConsumptionProbe probe = mock(ConsumptionProbe.class);
        when(probe.isConsumed()).thenReturn(false);
        when(probe.getNanosToWaitForRefill()).thenReturn(nanos);
        return probe;
    }

    private void unavailable() {
        when(service.tryConsume(anyString(), anyString(), anyLong(), any(Duration.class)))
                .thenThrow(new RateLimitService.StoreUnavailableException(null));
    }

    private void assertError(int status, String retryAfter, String message) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Retry-After")).isEqualTo(retryAfter);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(response.getContentAsString().trim())
                .isEqualTo("{\"message\":\"" + message + "\"}");
        verifyNoInteractions(chain);
    }

    @ParameterizedTest
    @CsvSource({
            "login,login,5,1",
            "signup,signup,3,1",
            "verify-email,verify-email,10,1",
            "resend-verification,resend-verification,3,15",
            "forgot-password,forgot-password,3,15",
            "reset-password,reset-password,5,1"
    })
    void shouldApplyPublicPolicy(String route, String operation, long capacity, long minutes) throws Exception {
        allowAll();
        var request = request("POST", "/users/auth/" + route);
        filter.doFilter(request, response, chain);
        verify(service).tryConsume(operation, IP, capacity, Duration.ofMinutes(minutes));
        verifyNoMoreInteractions(service);
        verify(chain).doFilter(request, response);
    }

    @ParameterizedTest
    @CsvSource({
            "POST,/memories/publish,publish-memory,10",
            "POST,/comments/publish/123,publish-comment,20",
            "GET,/users/search,search-users,30",
            "POST,/tags/register,register-tag,10",
            "PATCH,/tags/update/123,update-tag,20",
            "DELETE,/tags/delete/123,delete-tag,20"
    })
    void shouldApplyGeneralAndSpecificPolicies(String method, String path, String operation, long capacity) throws Exception {
        authenticate();
        allowAll();
        var request = request(method, path);
        filter.doFilter(request, response, chain);
        var order = inOrder(service, chain);
        order.verify(service).tryConsume("general", USER_ID, 120, MINUTE);
        order.verify(service).tryConsume(operation, USER_ID, capacity, MINUTE);
        order.verify(chain).doFilter(request, response);
        verifyNoMoreInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"GET,/tags/all", "GET,/tags/user/all", "GET,/tags/all/default", "GET,/memories/for-you", "PATCH,/users/me", "POST,/memories/like/123"})
    void shouldApplyOnlyGeneralPolicy(String method, String path) throws Exception {
        authenticate();
        allowAll();
        var request = request(method, path);
        filter.doFilter(request, response, chain);
        verify(service).tryConsume("general", USER_ID, 120, MINUTE);
        verifyNoMoreInteractions(service);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldSkipOptions() throws Exception {
        authenticate();
        var request = request("OPTIONS", "/users/auth/login");
        filter.doFilter(request, response, chain);
        verifyNoInteractions(service);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldLeaveUnauthenticatedProtectedRequestToSecurity() throws Exception {
        var request = request("GET", "/users/me");
        filter.doFilter(request, response, chain);
        verifyNoInteractions(service);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldIgnorePublicPolicyForOtherMethods() throws Exception {
        var request = request("GET", "/users/auth/login");
        filter.doFilter(request, response, chain);
        verifyNoInteractions(service);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldApplyPublicAndGeneralPolicyForAuthenticatedLogin() throws Exception {
        authenticate();
        allowAll();
        var request = request("POST", "/users/auth/login");
        filter.doFilter(request, response, chain);
        var order = inOrder(service, chain);
        order.verify(service).tryConsume("login", IP, 5, MINUTE);
        order.verify(service).tryConsume("general", USER_ID, 120, MINUTE);
        order.verify(chain).doFilter(request, response);
    }

    @ParameterizedTest
    @CsvSource({"0,1", "1,1", "1000000000,1", "1000000001,2", "2500000000,3"})
    void shouldReturn429AndRoundRetryAfter(long nanos, String seconds) throws Exception {
        ConsumptionProbe probe = denied(nanos);
        when(service.tryConsume("login", IP, 5, MINUTE)).thenReturn(probe);
        filter.doFilter(request("POST", "/users/auth/login"), response, chain);
        assertError(429, seconds, "Too many requests. Please try again later.");
    }

    @Test
    void shouldStopBeforeSpecificPolicyWhenGeneralLimitExceeded() throws Exception {
        authenticate();
        ConsumptionProbe probe = denied(TimeUnit.SECONDS.toNanos(2));
        when(service.tryConsume("general", USER_ID, 120, MINUTE))
                .thenReturn(probe);
        filter.doFilter(request("POST", "/tags/register"), response, chain);
        verify(service).tryConsume("general", USER_ID, 120, MINUTE);
        verifyNoMoreInteractions(service);
        assertError(429, "2", "Too many requests. Please try again later.");
    }

    @Test
    void shouldStopWhenSpecificLimitExceeded() throws Exception {
        authenticate();
        allowAll();
        ConsumptionProbe probe = denied(TimeUnit.SECONDS.toNanos(6));
        when(service.tryConsume("register-tag", USER_ID, 10, MINUTE))
                .thenReturn(probe);
        filter.doFilter(request("POST", "/tags/register"), response, chain);
        verify(service).tryConsume("general", USER_ID, 120, MINUTE);
        verify(service).tryConsume("register-tag", USER_ID, 10, MINUTE);
        assertError(429, "6", "Too many requests. Please try again later.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"login", "signup", "verify-email", "resend-verification", "forgot-password", "reset-password"})
    void shouldFailClosedForPublicAuthentication(String route) throws Exception {
        unavailable();
        filter.doFilter(request("POST", "/users/auth/" + route), response, chain);
        assertError(503, "5", "Service temporarily unavailable. Please try again later.");
    }

    @ParameterizedTest
    @CsvSource({"POST,/memories/publish", "PUT,/users/me/password", "PATCH,/tags/update/123", "DELETE,/tags/delete/123"})
    void shouldFailClosedForAuthenticatedWrites(String method, String path) throws Exception {
        authenticate();
        unavailable();
        filter.doFilter(request(method, path), response, chain);
        assertError(503, "5", "Service temporarily unavailable. Please try again later.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldFailOpenForAuthenticatedReads(String method) throws Exception {
        authenticate();
        unavailable();
        var request = request(method, "/memories/for-you");
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Retry-After")).isNull();
    }

    @Test
    void shouldFailOpenWhenSpecificReadPolicyStoreFails() throws Exception {
        authenticate();
        allowAll();
        when(service.tryConsume("search-users", USER_ID, 30, MINUTE))
                .thenThrow(new RateLimitService.StoreUnavailableException(null));
        var request = request("GET", "/users/search");
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldFailClosedWhenSpecificWritePolicyStoreFails() throws Exception {
        authenticate();
        allowAll();
        when(service.tryConsume("register-tag", USER_ID, 10, MINUTE))
                .thenThrow(new RateLimitService.StoreUnavailableException(null));
        filter.doFilter(request("POST", "/tags/register"), response, chain);
        assertError(503, "5", "Service temporarily unavailable. Please try again later.");
    }

    @Test
    void shouldUseRailwayIpForPublicPolicy() throws Exception {
        filter = new RateLimitFilter(service, new ClientIpResolver("railway"));
        allowAll();
        var request = request("POST", "/users/auth/login");
        request.addHeader("X-Real-IP", "198.51.100.20");
        filter.doFilter(request, response, chain);
        verify(service).tryConsume("login", "198.51.100.20", 5, MINUTE);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldRejectMissingRailwayIp() throws Exception {
        filter = new RateLimitFilter(service, new ClientIpResolver("railway"));
        filter.doFilter(request("POST", "/users/auth/login"), response, chain);
        verifyNoInteractions(service);
        assertError(503, "5", "Client IP unavailable. Please try again later.");
    }

    @Test
    void shouldRejectInvalidRailwayIp() throws Exception {
        filter = new RateLimitFilter(service, new ClientIpResolver("railway"));
        var request = request("POST", "/users/auth/login");
        request.addHeader("X-Real-IP", "invalid");
        filter.doFilter(request, response, chain);
        verifyNoInteractions(service);
        assertError(503, "5", "Client IP unavailable. Please try again later.");
    }

    @Test
    void shouldPropagateUnexpectedServiceException() {
        var failure = new IllegalStateException("Unexpected failure");
        when(service.tryConsume("login", IP, 5, MINUTE)).thenThrow(failure);
        assertThatThrownBy(() -> filter.doFilter(request("POST", "/users/auth/login"), response, chain))
                .isSameAs(failure);
        verifyNoInteractions(chain);
    }

    @Test
    void shouldNotSwallowDownstreamException() throws Exception {
        authenticate();
        allowAll();
        var request = request("GET", "/users/me");
        var failure = new RateLimitService.StoreUnavailableException(null);
        doThrow(failure).when(chain).doFilter(request, response);
        assertThatThrownBy(() -> filter.doFilter(request, response, chain)).isSameAs(failure);
    }
}
