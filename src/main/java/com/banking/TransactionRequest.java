package com.banking;

import com.banking.exception.InvalidTransactionException;

import java.math.BigDecimal;

public record TransactionRequest(
        String transactionId,
        Type type,
        Integer sourceAccountId,
        Integer destinationAccountId,
        BigDecimal amount
) {

    public enum Type {
        DEPOSIT,
        WITHDRAWAL,
        TRANSFER
    }

    public TransactionRequest {

        // Validate transaction ID.
        if (transactionId == null || transactionId.isBlank()
                || transactionId.length() > 64) {

            throw new InvalidTransactionException(
                    "Transaction ID must contain 1 to 64 characters.");
        }

        // Validate transaction type.
        if (type == null) {
            throw new InvalidTransactionException(
                    "Transaction type is required.");
        }

        // Validate amount presence.
        if (amount == null) {
            throw new InvalidTransactionException(
                    "Amount is required.");
        }

        // Validate account fields according to the operation.
        boolean validAccounts = switch (type) {

            case DEPOSIT ->
                    sourceAccountId == null
                            && destinationAccountId != null;

            case WITHDRAWAL ->
                    sourceAccountId != null
                            && destinationAccountId == null;

            case TRANSFER ->
                    sourceAccountId != null
                            && destinationAccountId != null;
        };

        if (!validAccounts) {
            throw new InvalidTransactionException(
                    "Incorrect account fields for " + type);
        }
    }

    public static TransactionRequest deposit(
            String id, int accountId, BigDecimal amount) {

        return new TransactionRequest(
                id, Type.DEPOSIT, null, accountId, amount);
    }

    public static TransactionRequest withdrawal(
            String id, int accountId, BigDecimal amount) {

        return new TransactionRequest(
                id, Type.WITHDRAWAL, accountId, null, amount);
    }

    public static TransactionRequest transfer(
            String id, int fromId, int toId, BigDecimal amount) {

        return new TransactionRequest(
                id, Type.TRANSFER, fromId, toId, amount);
    }
}