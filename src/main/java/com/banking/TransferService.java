package com.banking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.concurrent.TimeUnit;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;

import com.banking.exception.AccountNotFoundException;
import com.banking.exception.DuplicateTransactionException;
import com.banking.exception.InsufficientBalanceException;
import com.banking.exception.InvalidTransactionException;

public class TransferService {

    private static final Logger LOG = LoggerFactory.getLogger(TransferService.class);
    private static final BigDecimal MAX_BALANCE = new BigDecimal("9999999999999.99");

    private static class TransferRejectedException extends IllegalArgumentException {
        TransferRejectedException(String reason) {
            super(reason);
        }
    }

    private static final class TransferCommitException extends SQLException {
        TransferCommitException(SQLException cause) {
            super("Could not confirm the transfer commit.",
                    cause.getSQLState(), cause.getErrorCode(), cause);
        }
    }

    // Existing Main.java uses this method for a new transfer.
    public static void transfer(Connection connection, int fromId, int toId,
                                BigDecimal amount) throws SQLException {

        transfer(connection, UUID.randomUUID().toString(), fromId, toId, amount);
    }

    // Callers retrying a request must pass its original transaction ID here.
    public static void transfer(Connection connection, String transactionId,
                                int fromId, int toId, BigDecimal amount)
            throws SQLException {

        long startedAt = System.nanoTime();

        if (transactionId == null || transactionId.isBlank()
                || transactionId.length() > 64) {
            throw new InvalidTransactionException(
                    "Transaction ID must contain between 1 and 64 characters.");
        }

        // MySQL must be able to store the submitted amount exactly.
        if (amount == null || amount.scale() > 2
                || amount.abs().compareTo(MAX_BALANCE) > 0) {
            throw new InvalidTransactionException(
                    "Amount must fit DECIMAL(15, 2) and have at most two decimal places.");
        }

        // The caller supplies a fresh connection dedicated to this transfer.
        connection.setAutoCommit(false);
        String rejectionReason = null;

        try {
            boolean registered = TransactionRepository.registerTransfer(
                    connection, transactionId, fromId, toId, amount);

            if (!registered) {
                throw new DuplicateTransactionException(transactionId);
            }

            // Business checks happen before either balance is changed.
            try {
                validateTransfer(connection, fromId, toId, amount);
            } catch (AccountNotFoundException
                     | InsufficientBalanceException
                     | InvalidTransactionException e) {

                rejectionReason = e.getMessage();
            }

            if (rejectionReason == null) {
                changeBalance(connection, fromId, amount.negate());
                changeBalance(connection, toId, amount);

                TransactionRepository.recordOutcome(
                        connection, transactionId,
                        TransactionRepository.Outcome.SUCCESS, "Transfer completed");
            } else {
                TransactionRepository.recordOutcome(
                        connection, transactionId,
                        TransactionRepository.Outcome.REJECTED, rejectionReason);
            }

            try {
                connection.commit();
            } catch (SQLException failure) {
                throw new TransferCommitException(failure);
            }

        } catch (SQLException | RuntimeException e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        }

        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
        boolean successful = rejectionReason == null;

        var logEvent = successful ? LOG.atInfo() : LOG.atWarn();
        logEvent.addKeyValue("transactionId", transactionId)
                .addKeyValue("operation", "TRANSFER")
                .addKeyValue("sourceAccount", maskAccount(fromId))
                .addKeyValue("destinationAccount", maskAccount(toId))
                .addKeyValue("result", successful ? "SUCCESS" : "REJECTED")
                .addKeyValue("durationMs", durationMs);

        if (!successful) {
            logEvent.addKeyValue("errorCategory", "BUSINESS_REJECTION");
        }

        logEvent.log("Transfer processed");

        // Tell Main about the rejection after its history row has been committed.
        if (rejectionReason != null) {
            throw new TransferRejectedException(rejectionReason);
        }
    }

    public static TransactionRepository.Outcome transferForProcessing(
            String transactionId, int fromId, int toId, BigDecimal amount)
            throws SQLException {

        long startedAt = System.nanoTime();
        TransactionRequest request = TransactionRequest.transfer(
                transactionId, fromId, toId, amount);
        Connection connection;

        try {
            connection = DatabaseConnection.open();
        } catch (SQLException failure) {
            FailureRecorder.record(request, FailureRecorder.Stage.CONNECT, failure, startedAt);

            throw failure;
        }

        TransactionRepository.Outcome confirmedOutcome = null;

        try (connection) {
            confirmedOutcome = transferForProcessing(
                    connection, transactionId, fromId, toId, amount);

            return confirmedOutcome;

        } catch (SQLException failure) {
            if (confirmedOutcome != null) {
                // Preserve the outcome already committed by MySQL.
                LOG.atError()
                        .addKeyValue("transactionId", transactionId)
                        .addKeyValue("operation", "TRANSFER")
                        .addKeyValue("sourceAccount", maskAccount(fromId))
                        .addKeyValue("destinationAccount", maskAccount(toId))
                        .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(
                                System.nanoTime() - startedAt))
                        .addKeyValue("result", confirmedOutcome.name())
                        .addKeyValue("errorCategory", "CONNECTION_CLEANUP")
                        .addKeyValue("sqlState", failure.getSQLState())
                        .addKeyValue("vendorCode", failure.getErrorCode())
                        .setCause(failure)
                        .log("Connection cleanup failed after transfer commit.");

                return confirmedOutcome;
            }

            FailureRecorder.Stage stage =
                    failure instanceof TransferCommitException
                            ? FailureRecorder.Stage.COMMIT
                            : FailureRecorder.Stage.PROCESS;

            FailureRecorder.record(request, stage, failure, startedAt);

            throw failure;
        }
    }

    public static TransactionRepository.Outcome transferForProcessing(
            Connection connection, String transactionId,
            int fromId, int toId, BigDecimal amount) throws SQLException {

        try {
            transfer(connection, transactionId, fromId, toId, amount);
            return TransactionRepository.Outcome.SUCCESS;
        } catch (TransferRejectedException e) {
            return TransactionRepository.Outcome.REJECTED;
        }
    }

    private static String maskAccount(int accountId) {
        return String.format(Locale.ROOT, "***%02d", Math.abs((long) accountId % 100));
    }

    private static void validateTransfer(Connection connection,
                                         int fromId,
                                         int toId,
                                         BigDecimal amount)
            throws SQLException {

        if (amount.signum() <= 0) {
            throw new InvalidTransactionException(
                    "Amount must be greater than zero.");
        }

        if (fromId == toId) {
            throw new InvalidTransactionException(
                    "Choose two different accounts.");
        }

        // Acquire locks in deterministic order.
        int firstId = Math.min(fromId, toId);
        int secondId = Math.max(fromId, toId);

        BigDecimal firstBalance =
                lockActiveAccount(connection, firstId);

        BigDecimal secondBalance =
                lockActiveAccount(connection, secondId);

        BigDecimal sourceBalance =
                (fromId == firstId) ? firstBalance : secondBalance;

        BigDecimal destinationBalance =
                (toId == firstId) ? firstBalance : secondBalance;

        if (sourceBalance.compareTo(amount) < 0) {
            throw new InsufficientBalanceException();
        }

        BigDecimal newDestinationBalance =
                destinationBalance.add(amount);

        if (newDestinationBalance.compareTo(MAX_BALANCE) > 0) {
            throw new InvalidTransactionException(
                    "Transfer would exceed the maximum destination account balance.");
        }
    }

    private static BigDecimal lockActiveAccount(Connection connection,
                                                int accountId)
            throws SQLException {

        String sql = """
            SELECT balance, status
            FROM account
            WHERE account_id = ?
            FOR UPDATE
            """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setInt(1, accountId);

            try (ResultSet result = statement.executeQuery()) {

                if (!result.next()) {
                    throw new AccountNotFoundException(accountId);
                }

                if (!"ACTIVE".equals(result.getString("status"))) {
                    throw new InvalidTransactionException(
                            "Account " + accountId + " is inactive.");
                }

                return result.getBigDecimal("balance");
            }
        }
    }

    private static void changeBalance(Connection connection, int accountId,
                                      BigDecimal change) throws SQLException {
        String sql = "UPDATE account SET balance = balance + ? WHERE account_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setBigDecimal(1, change);
            statement.setInt(2, accountId);

            if (statement.executeUpdate() != 1) {
                throw new SQLException("Could not update account " + accountId + ".");
            }
        }
    }
}