package com.memoriumm.services;

import com.memoriumm.config.FeedRankingConfig;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.repositories.MemoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FeedRankingServiceTest {

    @Mock private MemoryRepository repository;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> values;

    private static final Duration TTL = Duration.ofMinutes(15);
    private static final UUID VIEWER = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final String KEY = "feed:ranking:v1:" + VIEWER;
    private static final List<UUID> RANKING = List.of(FIRST, SECOND);
    private static final String SERIALIZED = FIRST + "," + SECOND;

    private FeedRankingService service;

    @BeforeEach
    void setUp() {
        service = new FeedRankingService(repository, redisTemplate,
                new FeedRankingConfig.Properties(TTL, 500,
                        new FeedRankingConfig.Weights(1, 3, 2, 5)));
        when(redisTemplate.opsForValue()).thenReturn(values);
    }

    private void stubRanking(List<UUID> ranking) {
        when(repository.findForYouRanking(VIEWER, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 1L, 3L, 2L, 5L,
                PageRequest.of(0, 500))).thenReturn(ranking);
    }

    @Test
    void shouldReturnCachedRankingInOriginalOrder() {
        when(values.get(KEY)).thenReturn(SERIALIZED);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verifyNoInteractions(repository);
        verify(values).get(KEY);
        verifyNoMoreInteractions(values);
    }

    @Test
    void shouldReturnCachedEmptyRanking() {
        when(values.get(KEY)).thenReturn("");
        assertEquals(List.of(), service.getRanking(VIEWER));
        verifyNoInteractions(repository);
        verify(values).get(KEY);
        verifyNoMoreInteractions(values);
    }

    @Test
    void shouldGenerateAndStoreRankingOnCacheMiss() {
        when(values.get(KEY)).thenReturn(null);
        stubRanking(RANKING);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verify(repository).findForYouRanking(VIEWER, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 1L, 3L, 2L, 5L, PageRequest.of(0, 500));
        verify(values).set(KEY, SERIALIZED, TTL);
    }

    @Test
    void shouldCacheEmptyDatabaseRanking() {
        stubRanking(List.of());
        assertEquals(List.of(), service.getRanking(VIEWER));
        verify(values).set(KEY, "", TTL);
    }

    @Test
    void shouldReplaceMalformedCachedRanking() {
        when(values.get(KEY)).thenReturn(FIRST + ",invalid-uuid");
        stubRanking(RANKING);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verify(values).set(KEY, SERIALIZED, TTL);
    }

    @Test
    void shouldReplaceCachedRankingWithTrailingSeparator() {
        when(values.get(KEY)).thenReturn(FIRST + ",");
        stubRanking(RANKING);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verify(values).set(KEY, SERIALIZED, TTL);
    }

    @Test
    void shouldFallBackToDatabaseWhenRedisReadFails() {
        when(values.get(KEY)).thenThrow(new DataAccessResourceFailureException("Redis unavailable"));
        stubRanking(RANKING);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verify(values).set(KEY, SERIALIZED, TTL);
    }

    @Test
    void shouldReturnDatabaseRankingWhenRedisWriteFails() {
        stubRanking(RANKING);
        doThrow(new DataAccessResourceFailureException("Redis unavailable"))
                .when(values).set(KEY, SERIALIZED, TTL);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verify(values).set(KEY, SERIALIZED, TTL);
    }

    @Test
    void shouldReturnDatabaseRankingWhenBothRedisOperationsFail() {
        when(values.get(KEY)).thenThrow(new DataAccessResourceFailureException("Redis unavailable"));
        doThrow(new DataAccessResourceFailureException("Redis unavailable"))
                .when(values).set(KEY, SERIALIZED, TTL);
        stubRanking(RANKING);
        assertEquals(RANKING, service.getRanking(VIEWER));
    }

    @Test
    void shouldRefreshRankingWithoutReadingCache() {
        List<UUID> refreshed = List.of(SECOND, FIRST);
        stubRanking(refreshed);
        assertEquals(refreshed, service.refreshRanking(VIEWER));
        verify(values, never()).get(anyString());
        verify(values).set(KEY, SECOND + "," + FIRST, TTL);
    }

    @Test
    void shouldRefreshEvenWhenRedisWriteFails() {
        stubRanking(RANKING);
        doThrow(new DataAccessResourceFailureException("Redis unavailable"))
                .when(values).set(KEY, SERIALIZED, TTL);
        assertEquals(RANKING, service.refreshRanking(VIEWER));
        verify(values, never()).get(anyString());
    }

    @Test
    void shouldUseIndependentCacheKeysForDifferentViewers() {
        UUID other = UUID.randomUUID();
        when(values.get(KEY)).thenReturn(FIRST.toString());
        when(values.get("feed:ranking:v1:" + other)).thenReturn(SECOND.toString());
        assertEquals(List.of(FIRST), service.getRanking(VIEWER));
        assertEquals(List.of(SECOND), service.getRanking(other));
        verifyNoInteractions(repository);
    }

    @Test
    void shouldUseConfiguredWeightsCapacityAndTtl() {
        Duration customTtl = Duration.ofMinutes(3);
        service = new FeedRankingService(repository, redisTemplate,
                new FeedRankingConfig.Properties(customTtl, 120,
                        new FeedRankingConfig.Weights(4, 8, 6, 12)));
        when(repository.findForYouRanking(VIEWER, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 4L, 8L, 6L, 12L,
                PageRequest.of(0, 120))).thenReturn(RANKING);
        assertEquals(RANKING, service.getRanking(VIEWER));
        verify(values).set(KEY, SERIALIZED, customTtl);
    }

    @Test
    void shouldPropagateDatabaseFailureWithoutCaching() {
        RuntimeException failure = new DataAccessResourceFailureException("Database unavailable");
        when(repository.findForYouRanking(VIEWER, PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC, 1L, 3L, 2L, 5L,
                PageRequest.of(0, 500))).thenThrow(failure);
        assertSame(failure, assertThrows(DataAccessResourceFailureException.class,
                () -> service.getRanking(VIEWER)));
        verify(values).get(KEY);
        verifyNoMoreInteractions(values);
    }
}
