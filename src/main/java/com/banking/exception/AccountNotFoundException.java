package com.banking.exception;

public final class AccountNotFoundException
        extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    public AccountNotFoundException(int accountId) {
        super("Account " + accountId + " was not found.");
    }
}