package ru.habr.hibernate.example.service;

public class ArticleSyncException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ArticleSyncException(String message, Throwable cause) {
        super(message, cause);
    }
}
