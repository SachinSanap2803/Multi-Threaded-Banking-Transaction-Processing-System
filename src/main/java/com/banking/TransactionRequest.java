package com.banking;

import java.math.BigDecimal;
import java.util.Objects;

public record TransactionRequest(
        String transactionId,
        Type type,
        Integer sourceAccountId,
        Integer destinationAccountId,
        BigDecimal amount
) {
    public enum Type {
        DEPOSIT, WITHDRAWAL, TRANSFER
    }

    public TransactionRequest {
        if (transactionId == null || transactionId.isBlank() || transactionId.length() > 64) {
            throw new IllegalArgumentException(
                    "Transaction ID must contain 1 to 64 characters.");
        }

        Objects.requireNonNull(type, "Transaction type is required.");
        Objects.requireNonNull(amount, "Amount is required.");

        boolean validAccounts = switch (type) {
            case DEPOSIT -> sourceAccountId == null && destinationAccountId != null;
            case WITHDRAWAL -> sourceAccountId != null && destinationAccountId == null;
            case TRANSFER -> sourceAccountId != null && destinationAccountId != null;
        };

        if (!validAccounts) {
            throw new IllegalArgumentException("Incorrect account fields for " + type);
        }
    }

    public static TransactionRequest deposit(String id, int accountId, BigDecimal amount) {
        return new TransactionRequest(id, Type.DEPOSIT, null, accountId, amount);
    }

    public static TransactionRequest withdrawal(String id, int accountId, BigDecimal amount) {
        return new TransactionRequest(id, Type.WITHDRAWAL, accountId, null, amount);
    }

    public static TransactionRequest transfer(String id, int fromId, int toId, BigDecimal amount) {
        return new TransactionRequest(id, Type.TRANSFER, fromId, toId, amount);
    }
}