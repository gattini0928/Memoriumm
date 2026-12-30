package com.memoriumm.services;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueryCacheServiceTest {

    private static final String PREFIX = "query:cache:v1:";
    private static final String KEY = "user-search:test:0:20";
    private static final String REDIS_KEY = PREFIX + KEY;
    private static final Duration TTL = Duration.ofMinutes(5);

    private static final TypeReference<String> STRING_TYPE =
            new TypeReference<>() {};

    private static final TypeReference<List<UUID>> IDS_TYPE =
            new TypeReference<>() {};

    private static final TypeReference<CachedPage> PAGE_TYPE =
            new TypeReference<>() {};

    public record CachedPage(List<UUID> userIds, long totalElements) {}

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> values;

    private ObjectMapper objectMapper;
    private QueryCacheService service;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().build();
        service = new QueryCacheService(redisTemplate, objectMapper);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldReturnCachedValueWithoutCallingLoader() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenReturn("\"cached\"");

        String result = service.getOrLoad(KEY, STRING_TYPE, TTL, () -> {
            throw new AssertionError("Cache hit must not call the loader");
        });

        assertThat(result).isEqualTo("cached");
        verify(values).get(REDIS_KEY);
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void shouldLoadAndCacheValueWhenKeyDoesNotExist() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenReturn(null);

        AtomicInteger calls = new AtomicInteger();

        String result = service.getOrLoad(KEY, STRING_TYPE, TTL, () -> {
            calls.incrementAndGet();
            return "database";
        });

        assertThat(result).isEqualTo("database");
        assertThat(calls.get()).isEqualTo(1);
        verify(values).set(REDIS_KEY, "\"database\"", TTL);
    }

    @Test
    void shouldDeserializeGenericListOfUuids() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        List<UUID> expected = List.of(UUID.randomUUID(), UUID.randomUUID());

        when(values.get(REDIS_KEY))
                .thenReturn(objectMapper.writeValueAsString(expected));

        List<UUID> result = service.getOrLoad(KEY, IDS_TYPE, TTL, () -> {
            throw new AssertionError("Cache hit must not call the loader");
        });

        assertThat(result).containsExactlyElementsOf(expected);
    }

    @Test
    void shouldPreserveCachedPageMetadataAndIdOrder() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        CachedPage expected = new CachedPage(
                List.of(UUID.randomUUID(), UUID.randomUUID()), 42
        );

        when(values.get(REDIS_KEY))
                .thenReturn(objectMapper.writeValueAsString(expected));

        CachedPage result = service.getOrLoad(KEY, PAGE_TYPE, TTL, () -> {
            throw new AssertionError("Cache hit must not call the loader");
        });

        assertThat(result).isEqualTo(expected);
    }

    @Test
    void shouldCacheEmptyCollections() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        List<UUID> result = service.getOrLoad(
                KEY, IDS_TYPE, TTL, List::of
        );

        assertThat(result).isEmpty();
        verify(values).set(REDIS_KEY, "[]", TTL);
    }

    @Test
    void shouldNotCacheNullLoaderResult() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        String result = service.getOrLoad(
                KEY, STRING_TYPE, TTL, () -> null
        );

        assertThat(result).isNull();
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void shouldReloadAndReplaceMalformedJson() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenReturn("{invalid-json");

        String result = service.getOrLoad(
                KEY, STRING_TYPE, TTL, () -> "fresh"
        );

        assertThat(result).isEqualTo("fresh");
        verify(values).set(REDIS_KEY, "\"fresh\"", TTL);
    }

    @Test
    void shouldReloadWhenCachedJsonHasWrongType() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenReturn("{\"unexpected\":true}");

        List<UUID> expected = List.of(UUID.randomUUID());

        List<UUID> result = service.getOrLoad(
                KEY, IDS_TYPE, TTL, () -> expected
        );

        assertThat(result).containsExactlyElementsOf(expected);
        verify(values).set(
                REDIS_KEY, objectMapper.writeValueAsString(expected), TTL
        );
    }

    @Test
    void shouldFallbackToLoaderWhenRedisReadFails() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenThrow(redisUnavailable());

        String result = service.getOrLoad(
                KEY, STRING_TYPE, TTL, () -> "database"
        );

        assertThat(result).isEqualTo("database");
        verify(values).set(REDIS_KEY, "\"database\"", TTL);
    }

    @Test
    void shouldReturnLoadedValueWhenRedisWriteFails() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        doThrow(redisUnavailable()).when(values)
                .set(REDIS_KEY, "\"database\"", TTL);

        String result = service.getOrLoad(
                KEY, STRING_TYPE, TTL, () -> "database"
        );

        assertThat(result).isEqualTo("database");
    }

    @Test
    void shouldFallbackWhenRedisReadAndWriteFail() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenThrow(redisUnavailable());

        doThrow(redisUnavailable()).when(values)
                .set(REDIS_KEY, "\"database\"", TTL);

        AtomicInteger calls = new AtomicInteger();

        String result = service.getOrLoad(KEY, STRING_TYPE, TTL, () -> {
            calls.incrementAndGet();
            return "database";
        });

        assertThat(result).isEqualTo("database");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void shouldPropagateLoaderFailureWithoutCaching() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        IllegalStateException failure = new IllegalStateException("Database failure");

        assertThatThrownBy(() -> service.getOrLoad(
                KEY, STRING_TYPE, TTL, () -> { throw failure; }
        )).isSameAs(failure);

        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void shouldPropagateLoaderFailureEvenWhenRedisIsUnavailable() {
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.get(REDIS_KEY)).thenThrow(redisUnavailable());

        IllegalStateException failure = new IllegalStateException("Database failure");

        assertThatThrownBy(() -> service.getOrLoad(
                KEY, STRING_TYPE, TTL, () -> { throw failure; }
        )).isSameAs(failure);

        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void shouldInvalidateOnlySpecifiedCacheKey() {
        service.invalidate(KEY);

        verify(redisTemplate).delete(REDIS_KEY);
    }

    @Test
    void shouldNotPropagateRedisFailureDuringInvalidation() {
        when(redisTemplate.delete(REDIS_KEY)).thenThrow(redisUnavailable());

        service.invalidate(KEY);

        verify(redisTemplate).delete(REDIS_KEY);
    }

    @Test
    void shouldInvalidateImmediatelyWithoutTransactionSynchronization() {
        service.invalidateAfterCommit(KEY);

        verify(redisTemplate).delete(REDIS_KEY);
    }

    @Test
    void shouldInvalidateOnlyAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        service.invalidateAfterCommit(KEY);

        verifyNoInteractions(redisTemplate);

        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();

        assertThat(synchronizations).hasSize(1);
        synchronizations.forEach(TransactionSynchronization::afterCommit);

        verify(redisTemplate).delete(REDIS_KEY);
    }

    @Test
    void shouldNotInvalidateAfterRollback() {
        TransactionSynchronizationManager.initSynchronization();

        service.invalidateAfterCommit(KEY);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(
                        TransactionSynchronization.STATUS_ROLLED_BACK
                ));

        verifyNoInteractions(redisTemplate);
    }

    @Test
    void shouldNotPropagateRedisFailureAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        when(redisTemplate.delete(REDIS_KEY)).thenThrow(redisUnavailable());

        service.invalidateAfterCommit(KEY);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

        verify(redisTemplate).delete(REDIS_KEY);
    }

    @Test
    void shouldReuseExistingNamespaceVersion() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        String version = UUID.randomUUID().toString();

        when(values.get(PREFIX + "community-tags:version"))
                .thenReturn(objectMapper.writeValueAsString(version));

        assertThat(service.getVersion("community-tags", TTL))
                .isEqualTo(version);

        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void shouldCreateAndCacheVersionWhenNamespaceHasNoVersion() {
        when(redisTemplate.opsForValue()).thenReturn(values);

        String version = service.getVersion("community-tags", TTL);

        assertThat(UUID.fromString(version)).isNotNull();

        verify(values).set(
                PREFIX + "community-tags:version",
                objectMapper.writeValueAsString(version),
                TTL
        );
    }

    private RedisConnectionFailureException redisUnavailable() {
        return new RedisConnectionFailureException("Redis unavailable");
    }
}
