package com.memoriumm.services;

import com.memoriumm.config.FeedRankingConfig;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.repositories.MemoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FeedRankingService {

    private static final Logger logger =
            LoggerFactory.getLogger(FeedRankingService.class);

    private static final String KEY_PREFIX = "feed:ranking:v1:";

    private final MemoryRepository memoryRepository;
    private final StringRedisTemplate redisTemplate;
    private final FeedRankingConfig.Properties properties;

    public FeedRankingService(
            MemoryRepository memoryRepository,
            StringRedisTemplate redisTemplate,
            FeedRankingConfig.Properties properties
    ) {
        this.memoryRepository = memoryRepository;
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<UUID> getRanking(UUID viewerID) {
        String key = buildKey(viewerID);

        try {
            String cached = redisTemplate.opsForValue().get(key);

            if (cached != null) {
                return deserialize(cached);
            }
        } catch (DataAccessException | IllegalArgumentException exception) {
            logger.warn(
                    "Não foi possível ler o ranking do feed para o usuário. {}",
                    viewerID,
                    exception
            );
        }

        List<UUID> ranking = generateRanking(viewerID);

        storeRanking(key, ranking);

        return ranking;
    }

    @Transactional(readOnly = true)
    public List<UUID> refreshRanking(UUID viewerID) {
        List<UUID> ranking = generateRanking(viewerID);

        storeRanking(buildKey(viewerID), ranking);

        return ranking;
    }

    private List<UUID> generateRanking(UUID viewerID) {
        FeedRankingConfig.Weights weights = properties.weights();

        return memoryRepository.findForYouRanking(
                viewerID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC,
                weights.like(),
                weights.autumnHype(),
                weights.comment(),
                weights.following(),
                PageRequest.of(0, properties.maxEntries())
        );
    }

    private void storeRanking(String key, List<UUID> ranking) {
        try {
            redisTemplate.opsForValue().set(
                    key,
                    serialize(ranking),
                    properties.ttl()
            );
        } catch (DataAccessException exception) {
            logger.warn(
                    "Não foi possível armazenar a classificação do feed para a chave. {}",
                    key,
                    exception
            );
        }
    }

    private String buildKey(UUID viewerID) {
        return KEY_PREFIX + viewerID;
    }

    private String serialize(List<UUID> ranking) {
        return ranking.stream()
                .map(UUID::toString)
                .collect(Collectors.joining(","));
    }

    private List<UUID> deserialize(String cached) {
        if (cached.isEmpty()) {
            return List.of();
        }

        return Arrays.stream(cached.split(",", -1))
                .map(UUID::fromString)
                .toList();
    }
}