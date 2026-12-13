package com.memoriumm.exception;

public class TagAlreadyExistsException extends RuntimeException {
    public TagAlreadyExistsException(String name) {

        super("A tag " + name + " já existe");
    }
}
