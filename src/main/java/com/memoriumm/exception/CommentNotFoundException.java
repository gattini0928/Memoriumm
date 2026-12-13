package com.memoriumm.exception;

public class CommentNotFoundException extends RuntimeException {
  public CommentNotFoundException() {
    super("Comentário não encontrado");
  }
}
