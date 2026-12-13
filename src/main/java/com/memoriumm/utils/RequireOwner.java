package com.memoriumm.utils;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.UUID;

public final class RequireOwner {

    private RequireOwner() {}

    public static void requireOwner(UUID userID) {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwt)
                || !userID.toString().equals(jwt.getToken().getSubject())) {

            throw new AccessDeniedException("Acesso negado");
        }
    }
}