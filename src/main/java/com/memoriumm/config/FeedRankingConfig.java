package com.memoriumm.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties(FeedRankingConfig.Properties.class)
public class FeedRankingConfig {

    @Validated
    @ConfigurationProperties(prefix = "app.feed-ranking")
    public record Properties(
            @NotNull Duration ttl,

            @Min(10)
            @Max(10000)
            int maxEntries,

            @NotNull
            @Valid
            Weights weights
    ) {

        @AssertTrue(message = "Feed ranking TTL must be at least one second")
        public boolean isTtlValid() {
            return ttl != null
                    && ttl.compareTo(Duration.ofSeconds(1)) >= 0;
        }
    }

    public record Weights(
            @Min(0) int like,
            @Min(0) int autumnHype,
            @Min(0) int comment,
            @Min(0) int following
    ) {
    }
}