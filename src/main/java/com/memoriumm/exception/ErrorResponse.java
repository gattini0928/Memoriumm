package com.memoriumm.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

public record ErrorResponse(
        String message,

        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        Map<String, String> errors
) {

    public ErrorResponse(String message) {
        this(message, Map.of());
    }
}