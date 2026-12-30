package com.memoriumm.config;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.TimeoutOptions;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import java.time.Duration;

@Configuration
public class RateLimitConfig {

    @Bean(destroyMethod = "shutdown")
    public RedisClient rateLimitRedisClient(
            @Value("${spring.data.redis.host:localhost}")
            String host,

            @Value("${spring.data.redis.port:6379}")
            int port,

            @Value("${spring.data.redis.username:}")
            String username,

            @Value("${spring.data.redis.password:}")
            String password,

            @Value("${spring.data.redis.database:0}")
            int database,

            @Value("${spring.data.redis.ssl.enabled:false}")
            boolean ssl,

            @Value("${spring.data.redis.timeout:2s}")
            Duration timeout,

            @Value("${spring.data.redis.connect-timeout:2s}")
            Duration connectTimeout
    ) {

        RedisURI.Builder builder = RedisURI.builder()
                .withHost(host)
                .withPort(port)
                .withDatabase(database)
                .withSsl(ssl)
                .withTimeout(timeout);

        if (!username.isBlank()) {
            builder.withAuthentication(username, password);
        } else if (!password.isBlank()) {
            builder.withPassword(password.toCharArray());
        }

        RedisClient client = RedisClient.create(builder.build());

        client.setOptions(
                ClientOptions.builder()
                        .autoReconnect(true)
                        .disconnectedBehavior(
                                ClientOptions.DisconnectedBehavior.REJECT_COMMANDS
                        )
                        .socketOptions(
                                SocketOptions.builder()
                                        .connectTimeout(connectTimeout)
                                        .build()
                        )
                        .timeoutOptions(
                                TimeoutOptions.enabled(timeout)
                        )
                        .build()
        );

        return client;
    }

    @Lazy
    @Bean(destroyMethod = "close")
    public StatefulRedisConnection<String, byte[]> rateLimitRedisConnection(
            RedisClient rateLimitRedisClient
    ) {

        return rateLimitRedisClient.connect(
                RedisCodec.of(
                        StringCodec.UTF8,
                        ByteArrayCodec.INSTANCE
                )
        );
    }

    @Lazy
    @Bean
    public ProxyManager<String> rateLimitProxyManager(
            StatefulRedisConnection<String, byte[]> rateLimitRedisConnection,
            @Value("${spring.data.redis.timeout:2s}")
            Duration timeout
    ) {

        return Bucket4jLettuce
                .casBasedBuilder(rateLimitRedisConnection)
                .requestTimeout(timeout)
                .expirationAfterWrite(
                        ExpirationAfterWriteStrategy
                                .basedOnTimeForRefillingBucketUpToMax(
                                        Duration.ofSeconds(30)
                                )
                )
                .build();
    }
}