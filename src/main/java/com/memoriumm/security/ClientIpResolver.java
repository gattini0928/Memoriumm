package com.memoriumm.security;

import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Enumeration;
import java.util.Optional;

public final class ClientIpResolver {

    private static final String REAL_IP_HEADER = "X-Real-IP";

    private static final String IPV4_PATTERN =
            "(?:0|[1-9][0-9]{0,2})";

    private final boolean railway;

    public ClientIpResolver(String ipSource) {

        this.railway = switch (ipSource) {

            case "direct" -> false;

            case "railway" -> true;

            default -> throw new IllegalArgumentException(
                    "Invalid rate limit IP source: " + ipSource
            );
        };
    }

    public Optional<String> resolve(HttpServletRequest request) {

        if (!railway) {
            return normalize(request.getRemoteAddr());
        }

        Enumeration<String> headers =
                request.getHeaders(REAL_IP_HEADER);

        if (headers == null || !headers.hasMoreElements()) {
            return Optional.empty();
        }

        String value = headers.nextElement();

        if (headers.hasMoreElements()) {
            return Optional.empty();
        }

        return normalize(value);
    }

    private Optional<String> normalize(String address) {

        if (address == null || address.isBlank()) {
            return Optional.empty();
        }

        String value = address.trim();

        if (value.contains(":")) {
            return normalizeIpv6(value);
        }

        return normalizeIpv4(value);
    }

    private Optional<String> normalizeIpv4(String address) {

        if (!address.matches(
                IPV4_PATTERN + "(\\." + IPV4_PATTERN + "){3}"
        )) {
            return Optional.empty();
        }

        for (String part : address.split("\\.")) {

            if (Integer.parseInt(part) > 255) {
                return Optional.empty();
            }
        }

        return Optional.of(address);
    }

    private Optional<String> normalizeIpv6(String address) {

        if (!address.matches("[0-9a-fA-F:.]{2,45}")) {
            return Optional.empty();
        }

        try {

            return Optional.of(
                    InetAddress.getByName(address)
                            .getHostAddress()
            );

        } catch (UnknownHostException exception) {
            return Optional.empty();
        }
    }
}