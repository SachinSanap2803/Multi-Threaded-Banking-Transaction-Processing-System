package com.banking;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public class TransactionRepository {

    public enum Outcome {
        SUCCESS, REJECTED, FAILED
    }

    public static boolean registerTransfer(Connection connection,
                                           String transactionId,
                                           int sourceAccountId,
                                           int destinationAccountId,
                                           BigDecimal amount) throws SQLException {
        return registerRequest(connection, transactionId, "TRANSFER",
                sourceAccountId, destinationAccountId, amount);
    }

    public static boolean registerWithdrawal(Connection connection,
                                             String transactionId,
                                             int accountId,
                                             BigDecimal amount) throws SQLException {
        return registerRequest(connection, transactionId, "WITHDRAWAL",
                accountId, null, amount);
    }

    public static boolean registerDeposit(Connection connection,
                                          String transactionId,
                                          int accountId,
                                          BigDecimal amount) throws SQLException {
        return registerRequest(connection, transactionId, "DEPOSIT",
                null, accountId, amount);
    }

    private static boolean registerRequest(Connection connection,
                                           String transactionId,
                                           String transactionType,
                                           Integer sourceAccountId,
                                           Integer destinationAccountId,
                                           BigDecimal amount) throws SQLException {
        String sql = """
            INSERT INTO bank_transaction
                (transaction_id, transaction_type, source_account_id,
                 destination_account_id, amount)
            VALUES (?, ?, ?, ?, ?)
            """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);
            statement.setString(2, transactionType);
            statement.setObject(3, sourceAccountId, java.sql.Types.INTEGER);
            statement.setObject(4, destinationAccountId, java.sql.Types.INTEGER);
            statement.setBigDecimal(5, amount);
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                return false; // This transaction ID already exists.
            }
            throw e;
        }
    }

    public static void recordOutcome(Connection connection,
                                     String transactionId,
                                     Outcome outcome,
                                     String reason) throws SQLException {
        String sql = """
                UPDATE bank_transaction
                SET status = ?, outcome_reason = ?, completed_at = CURRENT_TIMESTAMP(6)
                WHERE transaction_id = ? AND status = 'PENDING'
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, outcome.name());
            statement.setString(2, reason);
            statement.setString(3, transactionId);

            if (statement.executeUpdate() != 1) {
                throw new SQLException(
                        "No pending transaction found for ID: " + transactionId);
            }
        }
    }
}