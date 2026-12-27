package com.memoriumm.exception;

public class InvalidEmailTokenException extends RuntimeException {

    public InvalidEmailTokenException() {
        super("Token inválido ou expirado.");
    }
}
