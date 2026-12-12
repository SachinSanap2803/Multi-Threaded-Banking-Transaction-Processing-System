package com.banking.exception;

public final class InsufficientBalanceException
        extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    public InsufficientBalanceException() {
        super("Insufficient balance.");
    }
}