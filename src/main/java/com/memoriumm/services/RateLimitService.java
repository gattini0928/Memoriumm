package com.memoriumm.services;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeoutException;
import io.github.bucket4j.distributed.proxy.ProxyManager;

import io.lettuce.core.RedisException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class RateLimitService {

    private static final Logger logger =
            LoggerFactory.getLogger(RateLimitService.class);

    public static final long RETRY_AFTER_SECONDS = 5;

    private static final Duration RECOVERY_DELAY =
            Duration.ofSeconds(RETRY_AFTER_SECONDS);

    private final ObjectProvider<ProxyManager<String>> proxyManagerProvider;

    private final Object connectionLock = new Object();

    private volatile ProxyManager<String> proxyManager;

    private volatile long retryAtNanos = System.nanoTime();

    public RateLimitService(
            ObjectProvider<ProxyManager<String>> proxyManagerProvider
    ) {
        this.proxyManagerProvider = proxyManagerProvider;
    }

    public ConsumptionProbe tryConsume(
            String operation,
            String identifier,
            long capacity,
            Duration duration
    ) {

        checkAvailability();

        ProxyManager<String> manager = getProxyManager();

        String key = "ratelimit:" + operation + ":" + identifier;

        BucketConfiguration configuration =
                BucketConfiguration.builder()
                        .addLimit(limit -> limit
                                .capacity(capacity)
                                .refillGreedy(capacity, duration))
                        .build();

        try {

            Bucket bucket = manager.builder()
                    .build(key, () -> configuration);

            return bucket.tryConsumeAndReturnRemaining(1);

        } catch (RuntimeException exception) {

            throw handleFailure(exception);
        }
    }

    private ProxyManager<String> getProxyManager() {

        if (proxyManager != null) {
            return proxyManager;
        }

        synchronized (connectionLock) {

            checkAvailability();

            if (proxyManager == null) {

                try {
                    proxyManager = proxyManagerProvider.getObject();

                } catch (RuntimeException exception) {
                    throw handleFailure(exception);
                }
            }

            return proxyManager;
        }
    }

    private void checkAvailability() {

        if (retryAtNanos - System.nanoTime() > 0) {
            throw new StoreUnavailableException(null);
        }
    }

    private RuntimeException handleFailure(
            RuntimeException exception
    ) {

        if (!isRedisFailure(exception)) {
            return exception;
        }

        synchronized (connectionLock) {

            long now = System.nanoTime();

            if (retryAtNanos - now <= 0) {

                retryAtNanos =
                        now + RECOVERY_DELAY.toNanos();

                logger.warn(
                        "Redis indisponível para rate limiting. " +
                                "Novas tentativas em {} segundos. Causa: {}",
                        RETRY_AFTER_SECONDS,
                        exception.getClass().getSimpleName()
                );
            }
        }

        return new StoreUnavailableException(exception);
    }

    private boolean isRedisFailure(Throwable exception) {

        Throwable cause = exception;

        while (cause != null) {

            if (cause instanceof RedisException
                    || cause instanceof TimeoutException
                    || cause instanceof java.util.concurrent.TimeoutException) {

                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }

    public static final class StoreUnavailableException
            extends RuntimeException {

        public StoreUnavailableException(Throwable cause) {
            super("Rate limit storage unavailable", cause);
        }
    }
}