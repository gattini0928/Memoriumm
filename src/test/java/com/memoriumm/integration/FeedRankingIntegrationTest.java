package com.memoriumm.integration;

import com.memoriumm.config.FeedRankingConfig;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.services.FeedRankingService;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
@Timeout(30)
class FeedRankingIntegrationTest {

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(
            DockerImageName.parse("redis:8-alpine"))
            .withExposedPorts(6379);

    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate template;
    private MemoryRepository repository;
    private FeedRankingService service;
    private UUID viewer;
    private UUID first;
    private UUID second;
    private String key;

    @BeforeAll
    static void connect() {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(
                redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
    }

    @AfterAll
    static void disconnect() {
        if (factory != null) factory.destroy();
    }

    @BeforeEach
    void setUp() {
        repository = mock(MemoryRepository.class);
        service = createService(repository, Duration.ofMinutes(15));
        viewer = UUID.randomUUID();
        first = UUID.randomUUID();
        second = UUID.randomUUID();
        key = "feed:ranking:v1:" + viewer;
    }

    private FeedRankingService createService(MemoryRepository repo, Duration ttl) {
        return new FeedRankingService(repo, template,
                new FeedRankingConfig.Properties(ttl, 500,
                        new FeedRankingConfig.Weights(1, 3, 2, 5)));
    }

    private void stub(UUID id, List<UUID> ranking) {
        when(repository.findForYouRanking(id, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 1L, 3L, 2L, 5L,
                PageRequest.of(0, 500))).thenReturn(ranking);
    }

    @Test
    void shouldPersistRankingInOriginalOrder() {
        stub(viewer, List.of(second, first));
        assertEquals(List.of(second, first), service.getRanking(viewer));
        assertEquals(second + "," + first, template.opsForValue().get(key));
        assertEquals(List.of(second, first), service.getRanking(viewer));
        verify(repository, times(1)).findForYouRanking(viewer, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 1L, 3L, 2L, 5L, PageRequest.of(0, 500));
    }

    @Test
    void shouldShareRankingBetweenServiceInstances() {
        stub(viewer, List.of(first, second));
        service.getRanking(viewer);
        MemoryRepository other = mock(MemoryRepository.class);
        assertEquals(List.of(first, second), createService(other, Duration.ofMinutes(15)).getRanking(viewer));
        verifyNoInteractions(other);
    }

    @Test
    void shouldIsolateViewers() {
        UUID other = UUID.randomUUID();
        stub(viewer, List.of(first));
        stub(other, List.of(second));
        assertEquals(List.of(first), service.getRanking(viewer));
        assertEquals(List.of(second), service.getRanking(other));
        assertEquals(first.toString(), template.opsForValue().get(key));
        assertEquals(second.toString(), template.opsForValue().get("feed:ranking:v1:" + other));
    }

    @Test
    void shouldCacheEmptyRanking() {
        stub(viewer, List.of());
        assertTrue(service.getRanking(viewer).isEmpty());
        assertEquals("", template.opsForValue().get(key));
        assertTrue(service.getRanking(viewer).isEmpty());
        verify(repository, times(1)).findForYouRanking(viewer, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 1L, 3L, 2L, 5L, PageRequest.of(0, 500));
    }

    @Test
    void shouldSetConfiguredExpiration() {
        stub(viewer, List.of(first));
        service.getRanking(viewer);
        Long ttl = template.getExpire(key, TimeUnit.SECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 900);
    }

    @Test
    void shouldRegenerateExpiredRanking() throws InterruptedException {
        service = createService(repository, Duration.ofSeconds(1));
        stub(viewer, List.of(first));
        service.getRanking(viewer);
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (Boolean.TRUE.equals(template.hasKey(key)) && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(Boolean.FALSE, template.hasKey(key));
        stub(viewer, List.of(second));
        assertEquals(List.of(second), service.getRanking(viewer));
        assertEquals(second.toString(), template.opsForValue().get(key));
    }

    @Test
    void shouldReplaceRankingOnRefresh() {
        stub(viewer, List.of(first, second));
        service.getRanking(viewer);
        stub(viewer, List.of(second, first));
        assertEquals(List.of(second, first), service.refreshRanking(viewer));
        assertEquals(second + "," + first, template.opsForValue().get(key));
        assertEquals(List.of(second, first), service.getRanking(viewer));
    }

    @Test
    void shouldRepairCorruptedRanking() {
        template.opsForValue().set(key, "invalid-uuid");
        stub(viewer, List.of(first));
        assertEquals(List.of(first), service.getRanking(viewer));
        assertEquals(first.toString(), template.opsForValue().get(key));
        assertTrue(template.getExpire(key, TimeUnit.SECONDS) > 0);
    }

    @Test
    void shouldKeepCachedRankingUntilRefreshOrExpiration() {
        stub(viewer, List.of(first));
        service.getRanking(viewer);
        stub(viewer, List.of(second));
        assertEquals(List.of(first), service.getRanking(viewer));
        assertEquals(List.of(second), service.refreshRanking(viewer));
    }
}
