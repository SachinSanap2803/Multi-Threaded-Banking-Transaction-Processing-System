package com.banking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.concurrent.TimeUnit;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class WithdrawalService {

    private static final Logger LOG = LoggerFactory.getLogger(WithdrawalService.class);

    private static final BigDecimal MAX_AMOUNT =
            new BigDecimal("9999999999999.99");

    public static TransactionRepository.Outcome withdraw(
            String transactionId, int accountId, BigDecimal amount) throws SQLException {

        long startedAt = System.nanoTime();

        if (transactionId == null || transactionId.isBlank() || transactionId.length() > 64) {
            throw new IllegalArgumentException("Transaction ID must contain 1 to 64 characters.");
        }

        if (amount == null || amount.scale() > 2 || amount.abs().compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("Amount must fit DECIMAL(15, 2).");
        }

        FailureRecorder.Stage stage = FailureRecorder.Stage.CONNECT;
        TransactionRepository.Outcome confirmedOutcome = null;

        // Each withdrawal gets its own connection and database transaction.
        try (Connection connection = DatabaseConnection.open()) {
            stage = FailureRecorder.Stage.PROCESS;
            connection.setAutoCommit(false);

            try {
                boolean registered = TransactionRepository.registerWithdrawal(
                        connection, transactionId, accountId, amount);

                if (!registered) {
                    throw new IllegalArgumentException("Duplicate transaction ID: " + transactionId);
                }

                String rejectionReason = checkWithdrawal(connection, accountId, amount);
                TransactionRepository.Outcome outcome;

                if (rejectionReason == null) {
                    debitAccount(connection, accountId, amount);
                    outcome = TransactionRepository.Outcome.SUCCESS;
                    TransactionRepository.recordOutcome(
                            connection, transactionId, outcome, "Withdrawal completed");
                } else {
                    outcome = TransactionRepository.Outcome.REJECTED;
                    TransactionRepository.recordOutcome(
                            connection, transactionId, outcome, rejectionReason);
                }

                stage = FailureRecorder.Stage.COMMIT;
                connection.commit();
                confirmedOutcome = outcome;

                long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
                boolean successful = outcome == TransactionRepository.Outcome.SUCCESS;

                var logEvent = successful ? LOG.atInfo() : LOG.atWarn();
                logEvent.addKeyValue("transactionId", transactionId)
                        .addKeyValue("operation", "WITHDRAWAL")
                        .addKeyValue("account", "***" + Math.abs((long) accountId % 100))
                        .addKeyValue("result", outcome.name())
                        .addKeyValue("durationMs", durationMs);

                if (!successful) {
                    logEvent.addKeyValue("errorCategory", "BUSINESS_REJECTION");
                }

                logEvent.log("Withdrawal processed");
                return outcome;

            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        } catch (SQLException failure) {
            if (confirmedOutcome != null) {
                // Preserve the outcome already committed by MySQL.
                LOG.atError()
                        .addKeyValue("transactionId", transactionId)
                        .addKeyValue("operation", "WITHDRAWAL")
                        .addKeyValue("result", confirmedOutcome.name())
                        .addKeyValue("errorCategory", "CONNECTION_CLEANUP")
                        .addKeyValue("sqlState", failure.getSQLState())
                        .addKeyValue("vendorCode", failure.getErrorCode())
                        .setCause(failure)
                        .log("Connection cleanup failed after withdrawal commit.");

                return confirmedOutcome;
            }

            FailureRecorder.record(
                    transactionId,
                    TransactionRequest.Type.WITHDRAWAL,
                    stage,
                    failure
            );

            throw failure;
        }
    }

    private static String checkWithdrawal(Connection connection, int accountId,
                                          BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            return "Withdrawal amount must be greater than zero.";
        }

        String sql = "SELECT balance, status FROM account WHERE account_id = ? FOR UPDATE";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);

            try (ResultSet account = statement.executeQuery()) {
                if (!account.next()) {
                    return "Account " + accountId + " was not found.";
                }
                if (!"ACTIVE".equals(account.getString("status"))) {
                    return "Account " + accountId + " is inactive.";
                }
                if (account.getBigDecimal("balance").compareTo(amount) < 0) {
                    return "Insufficient balance.";
                }
                return null;
            }
        }
    }

    private static void debitAccount(Connection connection, int accountId,
                                     BigDecimal amount) throws SQLException {
        String sql = "UPDATE account SET balance = balance - ? WHERE account_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setBigDecimal(1, amount);
            statement.setInt(2, accountId);

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Could not debit account " + accountId + ".");
            }
        }
    }
}