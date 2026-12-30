package com.memoriumm.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.function.Supplier;

@Service
public class QueryCacheService {

    private static final Logger logger =
            LoggerFactory.getLogger(QueryCacheService.class);

    private static final String KEY_PREFIX = "query:cache:v1:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public QueryCacheService(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public <T> T getOrLoad(
            String key,
            TypeReference<T> type,
            Duration ttl,
            Supplier<T> loader
    ) {
        String cacheKey = KEY_PREFIX + key;

        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);

            if (cached != null) {
                return objectMapper.readValue(cached, type);
            }
        } catch (DataAccessException | tools.jackson.core.JacksonException exception) {
            logger.warn("Não foi possível ler o cache: {}", cacheKey, exception);
        }

        T result = loader.get();

        if (result != null) {
            try {
                redisTemplate.opsForValue().set(
                        cacheKey,
                        objectMapper.writeValueAsString(result),
                        ttl
                );
            } catch (DataAccessException | tools.jackson.core.JacksonException exception) {
                logger.warn("Não foi possível armazenar a query no cache: {}", cacheKey, exception);
            }
        }

        return result;
    }

    public void invalidate(String key) {
        String cacheKey = KEY_PREFIX + key;

        try {
            redisTemplate.delete(cacheKey);
        } catch (DataAccessException exception) {
            logger.warn("Não foi possível invalidar a busca no cache: {}", cacheKey, exception);
        }
    }

    public void invalidateAfterCommit(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidate(key);
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        invalidate(key);
                    }
                }
        );
    }

    public String getVersion(String namespace, Duration ttl) {
        return getOrLoad(
                namespace + ":version",
                new TypeReference<String>() {},
                ttl,
                () -> java.util.UUID.randomUUID().toString()
        );
    }
}