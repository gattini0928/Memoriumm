package com.memoriumm.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private ResponseEntity<ErrorResponse> fieldError(
            HttpStatus status,
            String field,
            String message
    ) {
        String safeMessage = Objects.requireNonNullElse(
                message,
                "Campo inválido"
        );

        return ResponseEntity
                .status(status)
                .body(new ErrorResponse(
                        safeMessage,
                        Map.of(field, safeMessage)
                ));
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleEmailExists(
            EmailAlreadyExistsException ex
    ) {
        return fieldError(
                HttpStatus.CONFLICT,
                "email",
                ex.getMessage()
        );
    }

    @ExceptionHandler(UsernameAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleUsernameExists(
            UsernameAlreadyExistsException ex
    ) {
        return fieldError(
                HttpStatus.CONFLICT,
                "username",
                ex.getMessage()
        );
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(
            UserNotFoundException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(InvalidPasswordException.class)
    public ResponseEntity<ErrorResponse> handleInvalidPassword(
            InvalidPasswordException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(InvalidCreatePasswordException.class)
    public ResponseEntity<ErrorResponse> handleInvalidPasswordSignup(
            InvalidCreatePasswordException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "password",
                ex.getMessage()
        );
    }

    @ExceptionHandler(InvalidEmailException.class)
    public ResponseEntity<ErrorResponse> handleInvalidEmail(
            InvalidEmailException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "email",
                ex.getMessage()
        );
    }

    @ExceptionHandler(InvalidUsernameException.class)
    public ResponseEntity<ErrorResponse> handleInvalidUsername(
            InvalidUsernameException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "username",
                ex.getMessage()
        );
    }

    @ExceptionHandler(InvalidNameException.class)
    public ResponseEntity<ErrorResponse> handleInvalidName(
            InvalidNameException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "name",
                ex.getMessage()
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex
    ) {
        Map<String, String> errors = new LinkedHashMap<>();

        ex.getBindingResult()
                .getFieldErrors()
                .forEach(error -> errors.putIfAbsent(
                        error.getField(),
                        Objects.requireNonNullElse(
                                error.getDefaultMessage(),
                                "Campo inválido"
                        )
                ));

        String message = errors.values()
                .stream()
                .findFirst()
                .orElse("Dados inválidos");

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(message, errors));
    }

    @ExceptionHandler(InvalidTitleException.class)
    public ResponseEntity<ErrorResponse> handleInvalidTitle(
            InvalidTitleException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "title",
                ex.getMessage()
        );
    }

    @ExceptionHandler(InvalidDescriptionException.class)
    public ResponseEntity<ErrorResponse> handleInvalidDescription(
            InvalidDescriptionException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "description",
                ex.getMessage()
        );
    }

    @ExceptionHandler(InvalidVisibilityException.class)
    public ResponseEntity<ErrorResponse> handleInvalidVisibility(
            InvalidVisibilityException ex
    ) {
        return fieldError(
                HttpStatus.BAD_REQUEST,
                "visibility",
                ex.getMessage()
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(
            IllegalArgumentException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(MemoryNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleMemoryNotFound(
            MemoryNotFoundException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(FollowRequestNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleFollowRequestNotFound(
            FollowRequestNotFoundException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(TagAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleTagExists(
            TagAlreadyExistsException ex
    ) {
        return fieldError(
                HttpStatus.CONFLICT,
                "name",
                ex.getMessage()
        );
    }

    @ExceptionHandler(TagNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleTagNotFound(
            TagNotFoundException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(CommentNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleCommentNotFound(
            CommentNotFoundException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(InvalidEmailTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidEmailToken(
            InvalidEmailTokenException e
    ) {
        return ResponseEntity.badRequest()
                .body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(EmailNotVerifiedException.class)
    public ResponseEntity<ErrorResponse> handleEmailNotVerified(
            EmailNotVerifiedException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(ex.getMessage()));
    }

}