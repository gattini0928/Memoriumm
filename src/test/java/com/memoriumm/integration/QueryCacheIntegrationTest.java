package com.memoriumm.integration;

import com.memoriumm.services.QueryCacheService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(60)
class QueryCacheIntegrationTest {

    private static final String PASSWORD = "memoriumm-test-password";
    private static final String PREFIX = "query:cache:v1:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private static final TypeReference<String> STRING_TYPE =
            new TypeReference<>() {};

    private static final TypeReference<List<UUID>> IDS_TYPE =
            new TypeReference<>() {};

    private static final TypeReference<CachedPage> PAGE_TYPE =
            new TypeReference<>() {};

    public record CachedPage(List<UUID> userIds, long totalElements) {}

    @Container
    private static final GenericContainer<?> redis =
            new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
                    .withExposedPorts(6379)
                    .withCommand(
                            "redis-server",
                            "--requirepass", PASSWORD,
                            "--save", "",
                            "--appendonly", "no"
                    )
                    .waitingFor(Wait.forLogMessage(
                            ".*Ready to accept connections.*\\n", 1
                    ));

    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redisTemplate;
    private ObjectMapper objectMapper;
    private QueryCacheService service;

    @BeforeEach
    void setUp() {
        RedisStandaloneConfiguration redisConfiguration =
                new RedisStandaloneConfiguration(
                        redis.getHost(), redis.getMappedPort(6379)
                );

        redisConfiguration.setPassword(PASSWORD);

        LettuceClientConfiguration clientConfiguration =
                LettuceClientConfiguration.builder()
                        .commandTimeout(Duration.ofSeconds(2))
                        .shutdownTimeout(Duration.ZERO)
                        .build();

        connectionFactory = new LettuceConnectionFactory(
                redisConfiguration, clientConfiguration
        );

        connectionFactory.afterPropertiesSet();

        redisTemplate = new StringRedisTemplate(connectionFactory);

        objectMapper = JsonMapper.builder().build();

        // Only clears the dedicated Testcontainers Redis.
        try (RedisConnection connection = connectionFactory.getConnection()) {
            connection.serverCommands().flushDb();
        }

        service = new QueryCacheService(redisTemplate, objectMapper);
    }

    @AfterEach
    void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void shouldLoadOnceAndReadValueFromRealRedis() {
        AtomicInteger databaseCalls = new AtomicInteger();

        String first = service.getOrLoad("search", STRING_TYPE, TTL, () -> {
            databaseCalls.incrementAndGet();
            return "database";
        });

        String second = service.getOrLoad("search", STRING_TYPE, TTL, () -> {
            databaseCalls.incrementAndGet();
            return "unexpected";
        });

        assertThat(first).isEqualTo("database");
        assertThat(second).isEqualTo(first);
        assertThat(databaseCalls.get()).isEqualTo(1);

        assertThat(redisTemplate.opsForValue().get(PREFIX + "search"))
                .isEqualTo("\"database\"");
    }

    @Test
    void shouldStoreCorrectExpirationInRedis() {
        service.getOrLoad("ttl", STRING_TYPE, TTL, () -> "cached");

        Long remaining = redisTemplate.getExpire(
                PREFIX + "ttl", TimeUnit.MILLISECONDS
        );

        assertThat(remaining).isNotNull()
                .isPositive()
                .isLessThanOrEqualTo(TTL.toMillis());
    }

    @Test
    void shouldReloadAfterCacheExpires() throws InterruptedException {
        AtomicInteger calls = new AtomicInteger();

        String first = service.getOrLoad(
                "expires", STRING_TYPE, Duration.ofSeconds(1),
                () -> "value-" + calls.incrementAndGet()
        );

        await(() -> Boolean.FALSE.equals(
                redisTemplate.hasKey(PREFIX + "expires")
        ), Duration.ofSeconds(10));

        String second = service.getOrLoad(
                "expires", STRING_TYPE, TTL,
                () -> "value-" + calls.incrementAndGet()
        );

        assertThat(first).isEqualTo("value-1");
        assertThat(second).isEqualTo("value-2");
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void shouldShareCachedValuesBetweenServiceInstances() {
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());

        service.getOrLoad("shared", IDS_TYPE, TTL, () -> ids);

        QueryCacheService anotherInstance = new QueryCacheService(
                redisTemplate, JsonMapper.builder().build()
        );

        List<UUID> result = anotherInstance.getOrLoad(
                "shared", IDS_TYPE, TTL, () -> {
                    throw new AssertionError("Second instance must use Redis");
                }
        );

        assertThat(result).containsExactlyElementsOf(ids);
    }

    @Test
    void shouldRoundTripPageMetadataAndIdOrder() {
        CachedPage expected = new CachedPage(
                List.of(UUID.randomUUID(), UUID.randomUUID()), 21
        );

        service.getOrLoad("page", PAGE_TYPE, TTL, () -> expected);

        CachedPage result = service.getOrLoad("page", PAGE_TYPE, TTL, () -> {
            throw new AssertionError("Cached page must be used");
        });

        assertThat(result).isEqualTo(expected);
    }

    @Test
    void shouldSeparateUsersQueriesAndPageNumbers() {
        UUID firstUser = UUID.randomUUID();
        UUID secondUser = UUID.randomUUID();

        String firstPage = "user-search:" + firstUser + ":0:20:UNSORTED:maria";
        String secondPage = "user-search:" + firstUser + ":1:20:UNSORTED:maria";
        String anotherUser = "user-search:" + secondUser + ":0:20:UNSORTED:maria";
        String anotherQuery = "user-search:" + firstUser + ":0:20:UNSORTED:ana";

        service.getOrLoad(firstPage, STRING_TYPE, TTL, () -> "first-page");
        service.getOrLoad(secondPage, STRING_TYPE, TTL, () -> "second-page");
        service.getOrLoad(anotherUser, STRING_TYPE, TTL, () -> "other-user");
        service.getOrLoad(anotherQuery, STRING_TYPE, TTL, () -> "other-query");

        assertThat(readCachedString(firstPage)).isEqualTo("first-page");
        assertThat(readCachedString(secondPage)).isEqualTo("second-page");
        assertThat(readCachedString(anotherUser)).isEqualTo("other-user");
        assertThat(readCachedString(anotherQuery)).isEqualTo("other-query");
    }

    @Test
    void shouldCacheEmptyResultsWithoutCachingNull() {
        service.getOrLoad("empty", IDS_TYPE, TTL, List::of);

        List<UUID> result = service.getOrLoad("empty", IDS_TYPE, TTL, () -> {
            throw new AssertionError("Empty result should be cached");
        });

        assertThat(result).isEmpty();

        service.getOrLoad("null", STRING_TYPE, TTL, () -> null);

        assertThat(redisTemplate.hasKey(PREFIX + "null")).isFalse();
    }

    @Test
    void shouldDeleteCacheKeyAndReloadWithoutDeletingOtherKeys() {
        service.getOrLoad("target", STRING_TYPE, TTL, () -> "old");
        service.getOrLoad("unrelated", STRING_TYPE, TTL, () -> "keep");

        service.invalidate("target");

        assertThat(redisTemplate.hasKey(PREFIX + "target")).isFalse();
        assertThat(readCachedString("unrelated")).isEqualTo("keep");

        assertThat(service.getOrLoad(
                "target", STRING_TYPE, TTL, () -> "new"
        )).isEqualTo("new");
    }

    @Test
    void shouldReplaceCorruptedCacheEntry() {
        redisTemplate.opsForValue().set(
                PREFIX + "corrupted", "{invalid-json", TTL
        );

        assertThat(service.getOrLoad(
                "corrupted", STRING_TYPE, TTL, () -> "recovered"
        )).isEqualTo("recovered");

        assertThat(readCachedString("corrupted")).isEqualTo("recovered");
    }

    @Test
    void shouldNotCacheLoaderException() {
        IllegalStateException failure =
                new IllegalStateException("Database unavailable");

        assertThatThrownBy(() -> service.getOrLoad(
                "failed-loader", STRING_TYPE, TTL, () -> { throw failure; }
        )).isSameAs(failure);

        assertThat(redisTemplate.hasKey(PREFIX + "failed-loader")).isFalse();

        assertThat(service.getOrLoad(
                "failed-loader", STRING_TYPE, TTL, () -> "recovered"
        )).isEqualTo("recovered");
    }

    @Test
    void shouldReuseNamespaceVersionUntilInvalidated() {
        String firstVersion = service.getVersion("community-tags", TTL);

        assertThat(UUID.fromString(firstVersion)).isNotNull();
        assertThat(service.getVersion("community-tags", TTL))
                .isEqualTo(firstVersion);

        service.invalidate("community-tags:version");

        String secondVersion = service.getVersion("community-tags", TTL);

        assertThat(UUID.fromString(secondVersion)).isNotNull();
        assertThat(secondVersion).isNotEqualTo(firstVersion);
        assertThat(service.getVersion("community-tags", TTL))
                .isEqualTo(secondVersion);
    }

    @Test
    void shouldUseNewPageKeysAfterNamespaceInvalidation() {
        String firstVersion = service.getVersion("community-tags", TTL);
        String oldPage = "community-tags:" + firstVersion + ":0:20:UNSORTED";

        service.getOrLoad(oldPage, STRING_TYPE, TTL, () -> "old-tags");

        service.invalidateAfterCommit("community-tags:version");

        String secondVersion = service.getVersion("community-tags", TTL);
        String newPage = "community-tags:" + secondVersion + ":0:20:UNSORTED";

        assertThat(secondVersion).isNotEqualTo(firstVersion);

        assertThat(service.getOrLoad(
                newPage, STRING_TYPE, TTL, () -> "updated-tags"
        )).isEqualTo("updated-tags");

        // Old pages are unreachable via the new version and expire by TTL.
        assertThat(readCachedString(oldPage)).isEqualTo("old-tags");
        assertThat(redisTemplate.getExpire(PREFIX + oldPage)).isPositive();
    }

    @Test
    void shouldKeepNamespaceVersionsIndependent() {
        String first = service.getVersion("community-tags", TTL);
        String second = service.getVersion("another-namespace", TTL);

        service.invalidate("community-tags:version");

        assertThat(service.getVersion("community-tags", TTL))
                .isNotEqualTo(first);

        assertThat(service.getVersion("another-namespace", TTL))
                .isEqualTo(second);
    }

    @Test
    void shouldFallbackToLoaderDuringRealRedisOutageAndRecover()
            throws InterruptedException {

        // Establish a working Redis connection before simulating an outage.
        service.getOrLoad("before-outage", STRING_TYPE, TTL, () -> "existing");

        AtomicInteger calls = new AtomicInteger();

        DockerClientFactory.instance().client()
                .pauseContainerCmd(redis.getContainerId()).exec();

        try {
            String result = service.getOrLoad(
                    "during-outage", STRING_TYPE, TTL, () -> {
                        calls.incrementAndGet();
                        return "database-fallback";
                    }
            );

            assertThat(result).isEqualTo("database-fallback");
            assertThat(calls.get()).isEqualTo(1);

            // Cache invalidation failures must not fail the application.
            service.invalidate("before-outage");

        } finally {
            DockerClientFactory.instance().client()
                    .unpauseContainerCmd(redis.getContainerId()).exec();
        }

        await(() -> {
            try (RedisConnection connection = connectionFactory.getConnection()) {
                return "PONG".equals(connection.ping());
            } catch (RuntimeException exception) {
                return false;
            }
        }, Duration.ofSeconds(15));

        assertThat(service.getOrLoad(
                "after-recovery", STRING_TYPE, TTL, () -> "recovered"
        )).isEqualTo("recovered");

        assertThat(readCachedString("after-recovery"))
                .isEqualTo("recovered");
    }

    private String readCachedString(String key) {
        return service.getOrLoad(key, STRING_TYPE, TTL, () -> {
            throw new AssertionError("Expected cached value for " + key);
        });
    }

    private void await(BooleanSupplier condition, Duration timeout)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();

        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) {
                throw new AssertionError("Redis condition timed out: " + timeout);
            }
            Thread.sleep(50);
        }
    }
}
