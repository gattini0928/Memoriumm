package com.memoriumm.integration;

import com.memoriumm.config.RateLimitConfig;
import com.memoriumm.config.SecurityConfig;
import com.memoriumm.services.RateLimitService;
import com.memoriumm.services.RateLimitService.StoreUnavailableException;
import io.github.bucket4j.ConsumptionProbe;
import io.lettuce.core.RedisClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(90)
class RateLimitIntegrationTest {

    private static final String REDIS_PASSWORD = "memoriumm-test-password";
    private static final String IP_A = "192.0.2.10";
    private static final String IP_B = "192.0.2.11";
    private static final String USER_A = "123e4567-e89b-12d3-a456-426614174000";
    private static final String USER_B = "123e4567-e89b-12d3-a456-426614174001";
    private static final Duration LONG_WINDOW = Duration.ofHours(1);

    @Container
    private static final GenericContainer<?> redis =
            new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
                    .withExposedPorts(6379)
                    .withCommand(
                            "redis-server",
                            "--requirepass", REDIS_PASSWORD,
                            "--save", "",
                            "--appendonly", "no"
                    )
                    .waitingFor(
                            Wait.forLogMessage(
                                    ".*Ready to accept connections.*\\n",
                                    1
                            )
                    );

    private AnnotationConfigWebApplicationContext context;
    private RateLimitService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {

        assertThat(redisCommand("FLUSHDB")).isEqualTo("OK");

        context = createContext("direct");
        service = context.getBean(RateLimitService.class);
        mvc = createMvc(context);
    }

    @AfterEach
    void tearDown() {

        if (context != null) {
            context.close();
        }
    }

    private AnnotationConfigWebApplicationContext createContext(String ipSource) {

        AnnotationConfigWebApplicationContext application =
                new AnnotationConfigWebApplicationContext();

        application.setServletContext(new MockServletContext());

        application.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("rate-limit-integration", Map.of(
                        "spring.data.redis.host", redis.getHost(),
                        "spring.data.redis.port", redis.getMappedPort(6379),
                        "spring.data.redis.password", REDIS_PASSWORD,
                        "spring.data.redis.database", 0,
                        "spring.data.redis.ssl.enabled", false,
                        "spring.data.redis.timeout", "2s",
                        "spring.data.redis.connect-timeout", "2s",
                        "app.rate-limit.ip-source", ipSource,
                        "CORS_ALLOWED_ORIGINS", "http://localhost:5173"
                ))
        );

        application.addBeanFactoryPostProcessor(
                beanFactory -> beanFactory.setConversionService(
                        new ApplicationConversionService()
                )
        );

        application.register(IntegrationConfiguration.class);

        try {

            application.refresh();

            return application;

        } catch (RuntimeException | Error exception) {

            application.close();

            throw exception;
        }
    }

    private MockMvc createMvc(AnnotationConfigWebApplicationContext application) {

        return MockMvcBuilders.webAppContextSetup(application)
                .apply(springSecurity())
                .build();
    }

    private String redisCommand(String... arguments) throws Exception {

        List<String> command = new ArrayList<>(List.of(
                "redis-cli",
                "--no-auth-warning",
                "-a", REDIS_PASSWORD,
                "--raw"
        ));

        command.addAll(List.of(arguments));

        var result = redis.execInContainer(command.toArray(String[]::new));

        assertThat(result.getExitCode())
                .withFailMessage(result.getStderr())
                .isZero();

        return result.getStdout().trim();
    }

    private MockHttpServletRequestBuilder publicPost(String path, String ip) {

        return post(path)
                .servletPath(path)
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                });
    }

    private MockHttpServletRequestBuilder authenticatedPost(
            String path,
            String subject
    ) {

        return publicPost(path, IP_A)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + subject);
    }

    private MockHttpServletRequestBuilder authenticatedGet(
            String path,
            String subject
    ) {

        return get(path)
                .servletPath(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + subject);
    }

    private ConsumptionProbe consume(String operation, String identifier) {

        return service.tryConsume(operation, identifier, 5, LONG_WINDOW);
    }

    private void await(
            String description,
            Duration timeout,
            BooleanSupplier condition
    ) throws InterruptedException {

        long start = System.nanoTime();

        do {

            if (condition.getAsBoolean()) {
                return;
            }

            Thread.sleep(100);

        } while (System.nanoTime() - start < timeout.toNanos());

        throw new AssertionError("Timeout aguardando: " + description);
    }

    private boolean canConsumeAfterRecovery(
            RateLimitService target,
            String identifier
    ) {

        try {

            return target.tryConsume(
                    "recovery", identifier, 100, LONG_WINDOW
            ).isConsumed();

        } catch (StoreUnavailableException exception) {

            return false;
        }
    }

    private void pauseRedis() {

        DockerClientFactory.instance().client()
                .pauseContainerCmd(redis.getContainerId())
                .exec();
    }

    private void unpauseRedis() {

        DockerClientFactory.instance().client()
                .unpauseContainerCmd(redis.getContainerId())
                .exec();
    }

    @Test
    void shouldInitializeWithoutOpeningRedisConnection() {

        assertThat(context.isActive()).isTrue();

        assertThat(context.getBeanFactory()
                .containsSingleton("rateLimitRedisConnection"))
                .isFalse();

        assertThat(context.getBeanFactory()
                .containsSingleton("rateLimitProxyManager"))
                .isFalse();
    }

    @Test
    void shouldConsumeUntilCapacityIsExhausted() {

        for (long remaining = 4; remaining >= 0; remaining--) {

            ConsumptionProbe probe = consume("login", IP_A);

            assertThat(probe.isConsumed()).isTrue();
            assertThat(probe.getRemainingTokens()).isEqualTo(remaining);
        }

        ConsumptionProbe denied = consume("login", IP_A);

        assertThat(denied.isConsumed()).isFalse();
        assertThat(denied.getRemainingTokens()).isZero();
        assertThat(denied.getNanosToWaitForRefill()).isPositive();
    }

    @Test
    void shouldKeepBucketsIndependentForDifferentIdentifiers() {

        for (int i = 0; i < 5; i++) {
            assertThat(consume("login", IP_A).isConsumed()).isTrue();
        }

        assertThat(consume("login", IP_A).isConsumed()).isFalse();
        assertThat(consume("login", IP_B).isConsumed()).isTrue();
    }

    @Test
    void shouldKeepBucketsIndependentForDifferentOperations() {

        for (int i = 0; i < 5; i++) {
            assertThat(consume("login", IP_A).isConsumed()).isTrue();
        }

        assertThat(consume("login", IP_A).isConsumed()).isFalse();
        assertThat(consume("signup", IP_A).isConsumed()).isTrue();
    }

    @Test
    void shouldShareBucketBetweenIndependentSpringContexts() {

        String identifier = UUID.randomUUID().toString();

        try (var secondContext = createContext("direct")) {

            RateLimitService second =
                    secondContext.getBean(RateLimitService.class);

            assertThat(service).isNotSameAs(second);

            assertThat(service.tryConsume(
                    "shared", identifier, 2, LONG_WINDOW
            ).isConsumed()).isTrue();

            assertThat(second.tryConsume(
                    "shared", identifier, 2, LONG_WINDOW
            ).isConsumed()).isTrue();

            assertThat(service.tryConsume(
                    "shared", identifier, 2, LONG_WINDOW
            ).isConsumed()).isFalse();

            assertThat(second.tryConsume(
                    "shared", identifier, 2, LONG_WINDOW
            ).isConsumed()).isFalse();
        }
    }

    @Test
    void shouldRespectCapacityDuringConcurrentRequests() throws Exception {

        String identifier = UUID.randomUUID().toString();

        consume("warm-up", identifier);

        int requests = 16;
        int capacity = 5;

        CyclicBarrier barrier = new CyclicBarrier(requests);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            List<Future<Boolean>> futures = new ArrayList<>();

            for (int i = 0; i < requests; i++) {

                futures.add(executor.submit(() -> {

                    barrier.await(10, TimeUnit.SECONDS);

                    return service.tryConsume(
                            "concurrent", identifier, capacity, LONG_WINDOW
                    ).isConsumed();
                }));
            }

            int accepted = 0;

            for (Future<Boolean> future : futures) {

                if (future.get(20, TimeUnit.SECONDS)) {
                    accepted++;
                }
            }

            assertThat(accepted).isEqualTo(capacity);

            assertThat(service.tryConsume(
                    "concurrent", identifier, capacity, LONG_WINDOW
            ).isConsumed()).isFalse();
        }
    }

    @Test
    void shouldRefillBucketAutomatically() throws Exception {

        String identifier = UUID.randomUUID().toString();
        Duration window = Duration.ofSeconds(3);

        assertThat(service.tryConsume(
                "refill", identifier, 1, window
        ).isConsumed()).isTrue();

        assertThat(service.tryConsume(
                "refill", identifier, 1, window
        ).isConsumed()).isFalse();

        await("reabastecimento do bucket", Duration.ofSeconds(10), () ->
                service.tryConsume(
                        "refill", identifier, 1, window
                ).isConsumed()
        );
    }

    @Test
    void shouldExpireInactiveBucketInRedis() throws Exception {

        String identifier = UUID.randomUUID().toString();
        String key = "ratelimit:expiration:" + identifier;

        assertThat(service.tryConsume(
                "expiration", identifier, 1, Duration.ofSeconds(1)
        ).isConsumed()).isTrue();

        RedisClient client = context.getBean(RedisClient.class);

        try (var inspection = client.connect()) {

            var commands = inspection.sync();

            assertThat(commands.exists(key)).isEqualTo(1L);

            assertThat(commands.pttl(key))
                    .isPositive()
                    .isLessThanOrEqualTo(35_000L);

            await("expiração da chave Redis", Duration.ofSeconds(45), () ->
                    commands.exists(key) == 0L
            );

            assertThat(commands.pttl(key)).isEqualTo(-2L);
        }
    }

    @Test
    void shouldReturn429AfterPublicLoginLimit() throws Exception {

        for (int i = 0; i < 5; i++) {

            mvc.perform(publicPost("/users/auth/login", IP_A))
                    .andExpect(status().isNoContent());
        }

        var result = mvc.perform(publicPost("/users/auth/login", IP_A))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.message")
                        .value("Too many requests. Please try again later."))
                .andReturn();

        assertThat(Long.parseLong(
                result.getResponse().getHeader(HttpHeaders.RETRY_AFTER)
        )).isPositive();
    }

    @Test
    void shouldIgnoreForwardedHeadersInDirectMode() throws Exception {

        for (int i = 1; i <= 5; i++) {

            mvc.perform(publicPost("/users/auth/login", IP_A)
                            .header("X-Real-IP", "198.51.100." + i)
                            .header("X-Forwarded-For", "203.0.113." + i))
                    .andExpect(status().isNoContent());
        }

        mvc.perform(publicPost("/users/auth/login", IP_A)
                        .header("X-Real-IP", "198.51.100.6")
                        .header("X-Forwarded-For", "203.0.113.6"))
                .andExpect(status().isTooManyRequests());

        mvc.perform(publicPost("/users/auth/login", IP_B))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldUseRailwayForwardedIpAndRejectMissingOrInvalidHeader()
            throws Exception {

        try (var railwayContext = createContext("railway")) {

            MockMvc railwayMvc = createMvc(railwayContext);

            for (int i = 0; i < 5; i++) {

                railwayMvc.perform(publicPost("/users/auth/login", IP_A)
                                .header("X-Real-IP", IP_B))
                        .andExpect(status().isNoContent());
            }

            railwayMvc.perform(publicPost("/users/auth/login", IP_A)
                            .header("X-Real-IP", IP_B))
                    .andExpect(status().isTooManyRequests());

            railwayMvc.perform(publicPost("/users/auth/login", IP_A)
                            .header("X-Real-IP", "198.51.100.20"))
                    .andExpect(status().isNoContent());

            railwayMvc.perform(publicPost("/users/auth/login", IP_A))
                    .andExpect(status().isServiceUnavailable());

            railwayMvc.perform(publicPost("/users/auth/login", IP_A)
                            .header("X-Real-IP", "invalid"))
                    .andExpect(status().isServiceUnavailable());
        }
    }

    @Test
    void shouldApplyAuthenticatedPolicyByJwtSubjectInsteadOfIp()
            throws Exception {

        for (int i = 0; i < 10; i++) {

            mvc.perform(authenticatedPost("/memories/publish", USER_A))
                    .andExpect(status().isNoContent());
        }

        mvc.perform(authenticatedPost("/memories/publish", USER_A))
                .andExpect(status().isTooManyRequests());

        mvc.perform(authenticatedPost("/memories/publish", USER_B))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldApplyGeneralLimitAcrossAuthenticatedEndpoints()
            throws Exception {

        for (int i = 0; i < 120; i++) {

            assertThat(service.tryConsume(
                    "general", USER_A, 120, LONG_WINDOW
            ).isConsumed()).isTrue();
        }

        mvc.perform(authenticatedGet("/users/me", USER_A))
                .andExpect(status().isTooManyRequests());

        mvc.perform(authenticatedPost("/memories/publish", USER_A))
                .andExpect(status().isTooManyRequests());

        mvc.perform(authenticatedGet("/users/me", USER_B))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldRejectUnauthenticatedProtectedRequests() throws Exception {

        mvc.perform(get("/users/me").servletPath("/users/me"))
                .andExpect(status().isUnauthorized());

        mvc.perform(authenticatedGet("/users/me", "invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldInitializeWhenRedisIsUnavailableAndRecover()
            throws Exception {

        AnnotationConfigWebApplicationContext offlineContext = null;

        try {

            pauseRedis();

            try {

                offlineContext = createContext("direct");

                assertThat(offlineContext.isActive()).isTrue();

                assertThat(offlineContext.getBeanFactory()
                        .containsSingleton("rateLimitRedisConnection"))
                        .isFalse();

                RateLimitService offlineService =
                        offlineContext.getBean(RateLimitService.class);

                assertThatThrownBy(() -> offlineService.tryConsume(
                        "login", IP_A, 5, LONG_WINDOW
                )).isInstanceOf(StoreUnavailableException.class);

            } finally {

                unpauseRedis();
            }

            RateLimitService recovered =
                    offlineContext.getBean(RateLimitService.class);

            String identifier = UUID.randomUUID().toString();

            await("conexão inicial após retorno do Redis",
                    Duration.ofSeconds(25),
                    () -> canConsumeAfterRecovery(recovered, identifier));

        } finally {

            if (offlineContext != null) {
                offlineContext.close();
            }
        }
    }

    @Test
    void shouldFailClosedForWritesAndFailOpenForReadsDuringOutage()
            throws Exception {

        mvc.perform(authenticatedGet("/users/me", USER_A))
                .andExpect(status().isNoContent());

        pauseRedis();

        try {

            mvc.perform(publicPost("/users/auth/login", IP_A))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string(HttpHeaders.RETRY_AFTER, "5"))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(jsonPath("$.message").value(
                            "Service temporarily unavailable. Please try again later."
                    ));

            mvc.perform(authenticatedPost("/memories/publish", USER_A))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string(HttpHeaders.RETRY_AFTER, "5"));

            mvc.perform(authenticatedGet("/users/me", USER_A))
                    .andExpect(status().isNoContent());

        } finally {

            unpauseRedis();
        }

        String identifier = UUID.randomUUID().toString();

        await("recuperação durante execução", Duration.ofSeconds(25),
                () -> canConsumeAfterRecovery(service, identifier));

        mvc.perform(publicPost("/users/auth/login", IP_A))
                .andExpect(status().isNoContent());

        mvc.perform(authenticatedPost("/memories/publish", USER_A))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldReconnectAndPreserveExistingBucketAfterConnectionLoss()
            throws Exception {

        String identifier = UUID.randomUUID().toString();

        assertThat(service.tryConsume(
                "reconnect", identifier, 1, LONG_WINDOW
        ).isConsumed()).isTrue();

        String killed = redisCommand("CLIENT", "KILL", "TYPE", "normal", "SKIPME", "yes");

        assertThat(Long.parseLong(killed)).isPositive();

        await("reconexão automática e preservação do bucket",
                Duration.ofSeconds(25), () -> {

                    try {

                        ConsumptionProbe probe = service.tryConsume(
                                "reconnect", identifier, 1, LONG_WINDOW
                        );

                        assertThat(probe.isConsumed()).isFalse();

                        return true;

                    } catch (StoreUnavailableException exception) {

                        return false;
                    }
                });

        assertThat(consume("another-operation", identifier).isConsumed()).isTrue();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @Import({
            RateLimitConfig.class,
            RateLimitService.class,
            SecurityConfig.class,
            ProbeController.class
    })
    static class IntegrationConfiguration {

        @Bean
        static PropertySourcesPlaceholderConfigurer propertySourcesPlaceholderConfigurer() {

            return new PropertySourcesPlaceholderConfigurer();
        }

        @Bean
        JwtDecoder jwtDecoder() {

            return token -> {

                if (!USER_A.equals(token) && !USER_B.equals(token)) {
                    throw new BadJwtException("Token inválido para o teste");
                }

                Instant now = Instant.now();

                return Jwt.withTokenValue(token)
                        .header("alg", "HS256")
                        .subject(token)
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .build();
            };
        }
    }

    @RestController
    static class ProbeController {

        @PostMapping({
                "/users/auth/login",
                "/users/auth/signup",
                "/memories/publish"
        })
        ResponseEntity<Void> postProbe() {

            return ResponseEntity.noContent().build();
        }

        @GetMapping({"/users/me", "/users/search"})
        ResponseEntity<Void> getProbe() {

            return ResponseEntity.noContent().build();
        }
    }
}
