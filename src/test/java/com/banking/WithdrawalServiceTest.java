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

class WithdrawalServiceTest {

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

    private static void checkHistory(Connection connection, String transactionId,
                                     TransactionRepository.Outcome expected) throws SQLException {
        String sql = "SELECT status, outcome_reason FROM bank_transaction WHERE transaction_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Missing history for " + transactionId);
                assertEquals(expected.name(), row.getString("status"));
                if (expected == TransactionRepository.Outcome.REJECTED) {
                    assertEquals("Insufficient balance.", row.getString("outcome_reason"));
                }
            }
        }
    }

    private static void removeTestData(Connection connection, int accountId,
                                       String firstId, String secondId) throws SQLException {
        try (PreparedStatement history = connection.prepareStatement(
                "DELETE FROM bank_transaction WHERE transaction_id IN (?, ?)");
             PreparedStatement account = connection.prepareStatement(
                     "DELETE FROM account WHERE account_id = ?")) {
            history.setString(1, firstId);
            history.setString(2, secondId);
            history.executeUpdate();

            account.setInt(1, accountId);
            account.executeUpdate();
        }
    }
}