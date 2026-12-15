package com.banking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.concurrent.TimeUnit;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import com.banking.exception.AccountNotFoundException;
import com.banking.exception.DuplicateTransactionException;
import com.banking.exception.InvalidTransactionException;

public class DepositService {

    private static final Logger LOG = LoggerFactory.getLogger(DepositService.class);
    private static final BigDecimal MAX_BALANCE =
            new BigDecimal("9999999999999.99");

    public static TransactionRepository.Outcome deposit(
            String transactionId, int accountId, BigDecimal amount) throws SQLException {

        long startedAt = System.nanoTime();

        if (transactionId == null || transactionId.isBlank() || transactionId.length() > 64) {
            throw new InvalidTransactionException("Transaction ID must contain 1 to 64 characters.");
        }

        if (amount == null || amount.scale() > 2 || amount.abs().compareTo(MAX_BALANCE) > 0) {
            throw new InvalidTransactionException("Amount must fit DECIMAL(15, 2).");
        }

        FailureRecorder.Stage stage = FailureRecorder.Stage.CONNECT;
        TransactionRepository.Outcome confirmedOutcome = null;

        try (Connection connection = DatabaseConnection.open()) {
            stage = FailureRecorder.Stage.PROCESS;
            connection.setAutoCommit(false);

            try {
                boolean registered = TransactionRepository.registerDeposit(
                        connection, transactionId, accountId, amount);

                if (!registered) {
                    throw new DuplicateTransactionException(transactionId);
                }

                String reason;

                try {
                    reason = checkDeposit(connection, accountId, amount);
                } catch (AccountNotFoundException e) {
                    reason = e.getMessage();
                }

                TransactionRepository.Outcome outcome;

                if (reason == null) {
                    creditAccount(connection, accountId, amount);
                    outcome = TransactionRepository.Outcome.SUCCESS;
                    reason = "Deposit completed";
                } else {
                    outcome = TransactionRepository.Outcome.REJECTED;
                }

                TransactionRepository.recordOutcome(connection, transactionId, outcome, reason);

                stage = FailureRecorder.Stage.COMMIT;
                connection.commit();
                confirmedOutcome = outcome;

                long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
                boolean successful = outcome == TransactionRepository.Outcome.SUCCESS;

                var logEvent = successful ? LOG.atInfo() : LOG.atWarn();
                logEvent.addKeyValue("transactionId", transactionId)
                        .addKeyValue("operation", "DEPOSIT")
                        .addKeyValue("account", "***" + Math.abs((long) accountId % 100))
                        .addKeyValue("result", outcome.name())
                        .addKeyValue("durationMs", durationMs);

                if (!successful) {
                    logEvent.addKeyValue("errorCategory", "BUSINESS_REJECTION");
                }

                logEvent.log("Deposit processed");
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
                        .addKeyValue("operation", "DEPOSIT")
                        .addKeyValue("destinationAccount", String.format(
                                java.util.Locale.ROOT, "***%02d", Math.abs((long) accountId % 100)))
                        .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(
                                System.nanoTime() - startedAt))
                        .addKeyValue("result", confirmedOutcome.name())
                        .addKeyValue("errorCategory", "CONNECTION_CLEANUP")
                        .addKeyValue("sqlState", failure.getSQLState())
                        .addKeyValue("vendorCode", failure.getErrorCode())
                        .setCause(failure)
                        .log("Connection cleanup failed after deposit commit.");

                return confirmedOutcome;
            }

            FailureRecorder.record(
                    TransactionRequest.deposit(transactionId, accountId, amount),
                    stage,
                    failure,
                    startedAt
            );

            throw failure;
        }
    }

    private static String checkDeposit(Connection connection, int accountId,
                                       BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            return "Deposit amount must be greater than zero.";
        }

        String sql = "SELECT balance, status FROM account WHERE account_id = ? FOR UPDATE";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);

            try (ResultSet account = statement.executeQuery()) {
                if (!account.next()) {
                    throw new AccountNotFoundException(accountId);
                }
                if (!"ACTIVE".equals(account.getString("status"))) {
                    return "Account " + accountId + " is inactive.";
                }

                BigDecimal newBalance = account.getBigDecimal("balance").add(amount);
                if (newBalance.compareTo(MAX_BALANCE) > 0) {
                    return "Deposit would exceed the maximum account balance.";
                }
                return null;
            }
        }
    }

    private static void creditAccount(Connection connection, int accountId,
                                      BigDecimal amount) throws SQLException {
        String sql = "UPDATE account SET balance = balance + ? WHERE account_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setBigDecimal(1, amount);
            statement.setInt(2, accountId);

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Could not credit account " + accountId + ".");
            }
        }
    }
}