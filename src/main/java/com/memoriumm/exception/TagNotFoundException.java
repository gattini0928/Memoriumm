package com.memoriumm.exception;

public class TagNotFoundException extends RuntimeException {
    public TagNotFoundException() {
        super("Tag não encontrada");
    }
}
