package com.banking.exception;

public final class InvalidTransactionException
        extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    public InvalidTransactionException(String message) {
        super(message);
    }
}