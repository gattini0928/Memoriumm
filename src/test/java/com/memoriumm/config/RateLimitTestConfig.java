package com.memoriumm.config;

import com.memoriumm.services.RateLimitService;
import io.github.bucket4j.ConsumptionProbe;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.mockito.Mockito.*;

@TestConfiguration
public class RateLimitTestConfig {

    @Bean
    @Primary
    public RateLimitService testRateLimitService() {
        RateLimitService service = mock(RateLimitService.class);
        ConsumptionProbe probe = mock(ConsumptionProbe.class);

        when(probe.isConsumed()).thenReturn(true);

        when(service.tryConsume(
                anyString(),
                anyString(),
                anyLong(),
                any()
        )).thenReturn(probe);

        return service;
    }
}