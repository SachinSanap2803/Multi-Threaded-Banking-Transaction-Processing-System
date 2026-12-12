package com.banking;

import org.junit.jupiter.api.RepeatedTest;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WithdrawalServiceTest {

    @ParameterizedTest(name = "Withdrawal of {0} should return {1}")
    @CsvSource({
            "500.00, SUCCESS, 9500.00, Withdrawal completed",
            "10000.00, SUCCESS, 0.00, Withdrawal completed",
            "10000.01, REJECTED, 10000.00, Insufficient balance.",
            "0.00, REJECTED, 10000.00, Withdrawal amount must be greater than zero.",
            "-500.00, REJECTED, 10000.00, Withdrawal amount must be greater than zero."
    })
    void validatesWithdrawalAmount(String amount,
                                   TransactionRepository.Outcome expectedOutcome,
                                   String expectedBalance,
                                   String expectedReason) throws SQLException {

        int accountId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -1);
        String transactionId = UUID.randomUUID().toString();

        try (Connection connection = DatabaseConnection.open()) {
            createTestAccount(connection, accountId);

            try {
                TransactionRepository.Outcome result =
                        WithdrawalService.withdraw(
                                transactionId, accountId, new BigDecimal(amount));

                assertEquals(expectedOutcome, result);

                assertEquals(new BigDecimal(expectedBalance),
                        readBalance(connection, accountId));

                checkHistory(connection, transactionId,
                        expectedOutcome, expectedReason);

            } finally {
                removeTestData(connection, accountId, transactionId);
            }
        }
    }

    @Test
    void inactiveAccountRejectsWithdrawal() throws SQLException {
        int accountId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -1);
        String transactionId = UUID.randomUUID().toString();

        try (Connection connection = DatabaseConnection.open()) {
            createTestAccount(connection, accountId);

            try {
                String sql = "UPDATE account SET status = 'INACTIVE' WHERE account_id = ?";

                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setInt(1, accountId);
                    assertEquals(1, statement.executeUpdate());
                }

                TransactionRepository.Outcome result =
                        WithdrawalService.withdraw(
                                transactionId, accountId, new BigDecimal("500.00"));

                assertEquals(TransactionRepository.Outcome.REJECTED, result);

                assertEquals(new BigDecimal("10000.00"),
                        readBalance(connection, accountId));

                checkHistory(connection, transactionId,
                        TransactionRepository.Outcome.REJECTED,
                        "Account " + accountId + " is inactive.");

            } finally {
                removeTestData(connection, accountId, transactionId);
            }
        }
    }

    @Test
    void duplicateWithdrawalDebitsAccountOnlyOnce() throws SQLException {
        int accountId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -1);
        String transactionId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal("500.00");

        try (Connection connection = DatabaseConnection.open()) {
            createTestAccount(connection, accountId);

            try {
                assertEquals(TransactionRepository.Outcome.SUCCESS,
                        WithdrawalService.withdraw(transactionId, accountId, amount));

                IllegalArgumentException error = assertThrows(
                        IllegalArgumentException.class,
                        () -> WithdrawalService.withdraw(
                                transactionId, accountId, amount));

                assertEquals("Duplicate transaction ID: " + transactionId,
                        error.getMessage());

                assertEquals(new BigDecimal("9500.00"),
                        readBalance(connection, accountId));

                checkHistory(connection, transactionId,
                        TransactionRepository.Outcome.SUCCESS,
                        "Withdrawal completed");

            } finally {
                removeTestData(connection, accountId, transactionId);
            }
        }
    }

    @Test
    void nonExistingAccountRejectsWithdrawal() throws SQLException {
        int accountId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -1);
        String transactionId = UUID.randomUUID().toString();

        try (Connection connection = DatabaseConnection.open()) {
            String sql = "SELECT account_id FROM account WHERE account_id = ?";

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, accountId);

                try (ResultSet row = statement.executeQuery()) {
                    assertFalse(row.next(), "Test account must not exist");
                }
            }

            try {
                TransactionRepository.Outcome result =
                        WithdrawalService.withdraw(
                                transactionId, accountId, new BigDecimal("500.00"));

                assertEquals(TransactionRepository.Outcome.REJECTED, result);

                checkHistory(connection, transactionId,
                        TransactionRepository.Outcome.REJECTED,
                        "Account " + accountId + " was not found.");

            } finally {
                removeTransactionRecords(connection, transactionId);
            }
        }
    }

    @RepeatedTest(5)
    void onlyOneWithdrawalSucceeds() throws Exception {
        int accountId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -1);
        String id7000 = UUID.randomUUID().toString();
        String id5000 = UUID.randomUUID().toString();

        try (Connection setup = DatabaseConnection.open()) {
            createTestAccount(setup, accountId);

            ExecutorService workers = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            try {
                Future<TransactionRepository.Outcome> first = workers.submit(
                        withdrawalTask(id7000, accountId, "7000.00", ready, start));
                Future<TransactionRepository.Outcome> second = workers.submit(
                        withdrawalTask(id5000, accountId, "5000.00", ready, start));

                assertTrue(ready.await(10, TimeUnit.SECONDS), "Workers did not get ready");
                start.countDown();

                TransactionRepository.Outcome result7000 = first.get(30, TimeUnit.SECONDS);
                TransactionRepository.Outcome result5000 = second.get(30, TimeUnit.SECONDS);

                BigDecimal expectedBalance;
                if (result7000 == TransactionRepository.Outcome.SUCCESS) {
                    assertEquals(TransactionRepository.Outcome.REJECTED, result5000);
                    expectedBalance = new BigDecimal("3000.00");
                } else {
                    assertEquals(TransactionRepository.Outcome.REJECTED, result7000);
                    assertEquals(TransactionRepository.Outcome.SUCCESS, result5000);
                    expectedBalance = new BigDecimal("5000.00");
                }

                assertEquals(expectedBalance, readBalance(setup, accountId));
                checkHistory(setup, id7000, result7000);
                checkHistory(setup, id5000, result5000);
            } finally {
                start.countDown();
                workers.shutdownNow();
                if (!workers.awaitTermination(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Workers are still running. Test account retained: " + accountId);
                }
                removeTestData(setup, accountId, id7000, id5000);
            }
        }
    }

    private static Callable<TransactionRepository.Outcome> withdrawalTask(
            String transactionId, int accountId, String amount,
            CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for the start signal");
            }
            return WithdrawalService.withdraw(transactionId, accountId, new BigDecimal(amount));
        };
    }

    private static void createTestAccount(Connection connection, int accountId)
            throws SQLException {
        String sql = """
                INSERT INTO account (account_id, customer_id, balance, status)
                VALUES (?, 1, 10000.00, 'ACTIVE')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            statement.executeUpdate();
        }
    }

    private static BigDecimal readBalance(Connection connection, int accountId)
            throws SQLException {
        String sql = "SELECT balance FROM account WHERE account_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Test account is missing");
                return row.getBigDecimal("balance");
            }
        }
    }

    private static void checkHistory(Connection connection,
                                     String transactionId,
                                     TransactionRepository.Outcome expected)
            throws SQLException {

        String reason = expected == TransactionRepository.Outcome.SUCCESS
                ? "Withdrawal completed"
                : "Insufficient balance.";

        checkHistory(connection, transactionId, expected, reason);
    }

    private static void checkHistory(Connection connection,
                                     String transactionId,
                                     TransactionRepository.Outcome expected,
                                     String expectedReason) throws SQLException {

        String sql = """
            SELECT transaction_type, status, outcome_reason
            FROM bank_transaction
            WHERE transaction_id = ?
            """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);

            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Missing history for " + transactionId);
                assertEquals("WITHDRAWAL", row.getString("transaction_type"));
                assertEquals(expected.name(), row.getString("status"));
                assertEquals(expectedReason, row.getString("outcome_reason"));
                assertFalse(row.next(), "Duplicate history record found");
            }
        }
    }

    private static void removeTransactionRecords(Connection connection,
                                                 String... transactionIds)
            throws SQLException {

        try (PreparedStatement failure = connection.prepareStatement(
                "DELETE FROM failed_transaction WHERE transaction_id = ?");
             PreparedStatement history = connection.prepareStatement(
                     "DELETE FROM bank_transaction WHERE transaction_id = ?")) {

            for (String transactionId : transactionIds) {
                failure.setString(1, transactionId);
                failure.executeUpdate();

                history.setString(1, transactionId);
                history.executeUpdate();
            }
        }
    }

    private static void removeTestData(Connection connection,
                                       int accountId,
                                       String... transactionIds)
            throws SQLException {

        removeTransactionRecords(connection, transactionIds);

        try (PreparedStatement account = connection.prepareStatement(
                "DELETE FROM account WHERE account_id = ?")) {

            account.setInt(1, accountId);
            account.executeUpdate();
        }
    }
}