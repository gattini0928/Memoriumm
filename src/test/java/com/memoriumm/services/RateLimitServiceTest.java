package com.memoriumm.services;

import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.lettuce.core.RedisConnectionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RateLimitServiceTest {

    private ObjectProvider<ProxyManager<String>> provider;
    private ProxyManager<String> manager;
    private BucketProxy bucket;
    private RateLimitService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        provider = mock(ObjectProvider.class);
        manager = mock(ProxyManager.class, RETURNS_DEEP_STUBS);
        bucket = mock(BucketProxy.class);
        service = new RateLimitService(provider);
    }

    private void connect() {
        when(provider.getObject()).thenReturn(manager);
        when(manager.builder().build(any(String.class), any(java.util.function.Supplier.class))).thenReturn(bucket);
    }

    @Test
    void shouldNotConnectDuringConstruction() {
        verifyNoInteractions(provider);
    }

    @Test
    void shouldReturnSuccessfulConsumptionProbe() {
        connect();
        ConsumptionProbe probe = mock(ConsumptionProbe.class);
        when(bucket.tryConsumeAndReturnRemaining(1)).thenReturn(probe);
        assertThat(service.tryConsume("login", "192.0.2.1", 5, Duration.ofMinutes(1))).isSameAs(probe);
        verify(manager.builder()).build(eq("ratelimit:login:192.0.2.1"), any(java.util.function.Supplier.class));
        verify(bucket).tryConsumeAndReturnRemaining(1);
    }

    @Test
    void shouldReturnDeniedProbeWithoutThrowing() {
        connect();
        ConsumptionProbe probe = mock(ConsumptionProbe.class);
        when(probe.isConsumed()).thenReturn(false);
        when(bucket.tryConsumeAndReturnRemaining(1)).thenReturn(probe);
        assertThat(service.tryConsume("login", "ip", 5, Duration.ofMinutes(1)).isConsumed()).isFalse();
    }

    @Test
    void shouldReuseProxyManager() {
        connect();
        service.tryConsume("login", "ip", 5, Duration.ofMinutes(1));
        service.tryConsume("signup", "ip", 3, Duration.ofMinutes(1));
        verify(provider, times(1)).getObject();
        verify(bucket, times(2)).tryConsumeAndReturnRemaining(1);
    }

    @Test
    void shouldSeparateOperationsAndIdentifiers() {
        connect();
        service.tryConsume("login", "ip1", 5, Duration.ofMinutes(1));
        service.tryConsume("login", "ip2", 5, Duration.ofMinutes(1));
        service.tryConsume("signup", "ip1", 3, Duration.ofMinutes(1));
        verify(manager.builder()).build(eq("ratelimit:login:ip1"), any(java.util.function.Supplier.class));
        verify(manager.builder()).build(eq("ratelimit:login:ip2"), any(java.util.function.Supplier.class));
        verify(manager.builder()).build(eq("ratelimit:signup:ip1"), any(java.util.function.Supplier.class));
    }

    @Test
    void shouldTranslateInitialConnectionFailureAndApplyCooldown() {
        RedisConnectionException failure = new RedisConnectionException("offline");
        when(provider.getObject()).thenThrow(failure);
        assertThatThrownBy(() -> service.tryConsume("login", "ip", 5, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitService.StoreUnavailableException.class).hasCause(failure);
        assertThatThrownBy(() -> service.tryConsume("signup", "ip", 3, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitService.StoreUnavailableException.class);
        verify(provider, times(1)).getObject();
    }

    @Test
    void shouldTranslateWrappedRedisFailure() {
        RuntimeException failure = new IllegalStateException(new RedisConnectionException("offline"));
        when(provider.getObject()).thenThrow(failure);
        assertThatThrownBy(() -> service.tryConsume("login", "ip", 5, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitService.StoreUnavailableException.class).hasCause(failure);
    }

    @Test
    void shouldTranslateConsumptionFailureAndApplyCooldown() {
        connect();
        RedisConnectionException failure = new RedisConnectionException("offline");
        when(bucket.tryConsumeAndReturnRemaining(1)).thenThrow(failure);
        assertThatThrownBy(() -> service.tryConsume("general", "user", 120, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitService.StoreUnavailableException.class).hasCause(failure);
        assertThatThrownBy(() -> service.tryConsume("general", "other", 120, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitService.StoreUnavailableException.class);
        verify(bucket, times(1)).tryConsumeAndReturnRemaining(1);
    }

    @Test
    void shouldPropagateUnexpectedInitializationFailure() {
        IllegalStateException failure = new IllegalStateException("unexpected");
        when(provider.getObject()).thenThrow(failure);
        assertThatThrownBy(() -> service.tryConsume("login", "ip", 5, Duration.ofMinutes(1))).isSameAs(failure);
    }

    @Test
    void shouldPropagateUnexpectedConsumptionFailureWithoutCooldown() {
        connect();
        IllegalStateException failure = new IllegalStateException("unexpected");
        ConsumptionProbe probe = mock(ConsumptionProbe.class);
        when(bucket.tryConsumeAndReturnRemaining(1)).thenThrow(failure).thenReturn(probe);
        assertThatThrownBy(() -> service.tryConsume("login", "ip", 5, Duration.ofMinutes(1))).isSameAs(failure);
        assertThat(service.tryConsume("login", "ip", 5, Duration.ofMinutes(1))).isSameAs(probe);
    }
}
