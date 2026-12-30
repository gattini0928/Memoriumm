package com.memoriumm.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientIpResolverTest {

    private final ClientIpResolver direct =
            new ClientIpResolver("direct");

    private final ClientIpResolver railway =
            new ClientIpResolver("railway");

    @Test
    void shouldResolveDirectIp() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.setRemoteAddr("192.0.2.10");

        assertThat(direct.resolve(request))
                .contains("192.0.2.10");
    }

    @Test
    void shouldIgnoreForwardedHeadersInDirectMode() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.setRemoteAddr("192.0.2.10");

        request.addHeader("X-Real-IP", "198.51.100.20");
        request.addHeader("X-Forwarded-For", "203.0.113.30");

        assertThat(direct.resolve(request))
                .contains("192.0.2.10");
    }

    @Test
    void shouldResolveRailwayRealIp() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Real-IP", "192.0.2.10");

        assertThat(railway.resolve(request))
                .contains("192.0.2.10");
    }

    @Test
    void shouldRejectMissingRailwayHeader() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.setRemoteAddr("10.0.0.5");

        assertThat(railway.resolve(request))
                .isEmpty();
    }

    @Test
    void shouldRejectDuplicateHeaders() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader("X-Real-IP", "192.0.2.10");
        request.addHeader("X-Real-IP", "192.0.2.20");

        assertThat(railway.resolve(request))
                .isEmpty();
    }

    @Test
    void shouldIgnoreForwardedForInRailwayMode() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader("X-Real-IP", "192.0.2.10");
        request.addHeader("X-Forwarded-For", "192.0.2.20");

        assertThat(railway.resolve(request))
                .contains("192.0.2.10");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            " ",
            "unknown",
            "localhost",
            "999.999.999.999",
            "192.0.2.10:8080",
            "192.0.2.10, 192.0.2.20",
            "192.0.2",
            "192.00.2.10",
            "2001:::1"
    })
    void shouldRejectInvalidIp(String ip) {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader("X-Real-IP", ip);

        assertThat(railway.resolve(request))
                .isEmpty();
    }

    @Test
    void shouldNormalizeIpv6Addresses() {

        MockHttpServletRequest first =
                new MockHttpServletRequest();

        MockHttpServletRequest second =
                new MockHttpServletRequest();

        first.addHeader("X-Real-IP", "2001:db8::1");
        second.addHeader(
                "X-Real-IP",
                "2001:0db8:0000:0000:0000:0000:0000:0001"
        );

        assertThat(railway.resolve(first))
                .isPresent()
                .isEqualTo(railway.resolve(second));
    }

    @Test
    void shouldNormalizeIpv4MappedIpv6() {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader("X-Real-IP", "::ffff:192.0.2.10");

        assertThat(railway.resolve(request))
                .contains("192.0.2.10");
    }

    @Test
    void shouldRejectInvalidConfiguration() {

        assertThatThrownBy(
                () -> new ClientIpResolver("invalid")
        ).isInstanceOf(IllegalArgumentException.class);
    }
}

