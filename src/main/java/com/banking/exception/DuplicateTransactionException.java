package com.banking.exception;

public final class DuplicateTransactionException
        extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    public DuplicateTransactionException(String transactionId) {
        super("Duplicate transaction ID: " + transactionId);
    }
}