package com.memoriumm.exception;

public class MemoryNotFoundException extends RuntimeException {
    public MemoryNotFoundException() { super("Memória não encontrada");
    }
}
