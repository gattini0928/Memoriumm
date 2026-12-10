package com.memoriumm.exception;

public class FollowRequestNotFoundException extends RuntimeException {

    public FollowRequestNotFoundException() {
        super("Solicitação de seguidor não encontrada");
    }
}