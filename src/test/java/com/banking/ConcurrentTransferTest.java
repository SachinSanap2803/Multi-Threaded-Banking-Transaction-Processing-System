package com.banking;

import org.junit.jupiter.api.RepeatedTest;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConcurrentTransferTest {

    @RepeatedTest(5)
    void oppositeDirectionTransfersPreserveTotalBalance()
            throws Exception {

        int accountA = ThreadLocalRandom.current()
                .nextInt(-1_000_000_000, -2);

        int accountB = accountA + 1;

        String firstId = UUID.randomUUID().toString();
        String secondId = UUID.randomUUID().toString();

        try (Connection setup = DatabaseConnection.open()) {

            createTestAccounts(setup, accountA, accountB);

            ExecutorService workers = Executors.newFixedThreadPool(2);
            CyclicBarrier startBarrier = new CyclicBarrier(2);

            try {
                // Thread 1 transfers ₹3000 from A to B.
                Future<TransactionRepository.Outcome> first =
                        workers.submit(transferTask(
                                firstId,
                                accountA,
                                accountB,
                                "3000.00",
                                startBarrier));

                // Thread 2 transfers ₹2000 from B to A.
                Future<TransactionRepository.Outcome> second =
                        workers.submit(transferTask(
                                secondId,
                                accountB,
                                accountA,
                                "2000.00",
                                startBarrier));

                TransactionRepository.Outcome firstResult =
                        first.get(30, TimeUnit.SECONDS);

                TransactionRepository.Outcome secondResult =
                        second.get(30, TimeUnit.SECONDS);

                assertEquals(TransactionRepository.Outcome.SUCCESS,
                        firstResult);

                assertEquals(TransactionRepository.Outcome.SUCCESS,
                        secondResult);

                BigDecimal balanceA = readBalance(setup, accountA);
                BigDecimal balanceB = readBalance(setup, accountB);

                assertEquals(new BigDecimal("9000.00"), balanceA);
                assertEquals(new BigDecimal("11000.00"), balanceB);

                // Verify conservation of money.
                assertEquals(new BigDecimal("20000.00"),
                        balanceA.add(balanceB));

                assertTrue(balanceA.signum() >= 0);
                assertTrue(balanceB.signum() >= 0);

                verifyTransaction(setup, firstId,
                        accountA, accountB, "3000.00");

                verifyTransaction(setup, secondId,
                        accountB, accountA, "2000.00");

            } finally {
                workers.shutdownNow();

                if (!workers.awaitTermination(60, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Workers still running. Test accounts retained: "
                                    + accountA + ", " + accountB);
                }

                removeTestData(setup, accountA, accountB,
                        firstId, secondId);
            }
        }
    }

    private static Callable<TransactionRepository.Outcome> transferTask(
            String transactionId,
            int sourceId,
            int destinationId,
            String amount,
            CyclicBarrier startBarrier) {

        return () -> {
            try (Connection connection = DatabaseConnection.open()) {

                // Both workers obtain separate connections before starting.
                startBarrier.await(10, TimeUnit.SECONDS);

                return TransferService.transferForProcessing(
                        connection,
                        transactionId,
                        sourceId,
                        destinationId,
                        new BigDecimal(amount));
            }
        };
    }

    private static void createTestAccounts(Connection connection,
                                           int accountA,
                                           int accountB)
            throws SQLException {

        String sql = """
                INSERT INTO account
                    (account_id, customer_id, balance, status)
                VALUES
                    (?, 1, 10000.00, 'ACTIVE'),
                    (?, 1, 10000.00, 'ACTIVE')
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setInt(1, accountA);
            statement.setInt(2, accountB);

            assertEquals(2, statement.executeUpdate());
        }
    }

    private static BigDecimal readBalance(Connection connection,
                                          int accountId)
            throws SQLException {

        String sql =
                "SELECT balance FROM account WHERE account_id = ?";

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setInt(1, accountId);

            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(),
                        "Missing test account " + accountId);

                return row.getBigDecimal("balance");
            }
        }
    }

    private static void verifyTransaction(Connection connection,
                                          String transactionId,
                                          int sourceId,
                                          int destinationId,
                                          String amount)
            throws SQLException {

        String sql = """
                SELECT transaction_type, source_account_id,
                       destination_account_id, amount,
                       status, outcome_reason
                FROM bank_transaction
                WHERE transaction_id = ?
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, transactionId);

            try (ResultSet row = statement.executeQuery()) {

                assertTrue(row.next(),
                        "Transaction history missing");

                assertEquals("TRANSFER",
                        row.getString("transaction_type"));

                assertEquals(sourceId,
                        row.getInt("source_account_id"));

                assertEquals(destinationId,
                        row.getInt("destination_account_id"));

                assertEquals(new BigDecimal(amount),
                        row.getBigDecimal("amount"));

                assertEquals("SUCCESS",
                        row.getString("status"));

                assertEquals("Transfer completed",
                        row.getString("outcome_reason"));

                assertFalse(row.next(),
                        "Duplicate transaction history found");
            }
        }
    }

    private static void removeTestData(Connection connection,
                                       int accountA,
                                       int accountB,
                                       String firstId,
                                       String secondId)
            throws SQLException {

        try (PreparedStatement history = connection.prepareStatement(
                "DELETE FROM bank_transaction WHERE transaction_id IN (?, ?)");
             PreparedStatement accounts = connection.prepareStatement(
                     "DELETE FROM account WHERE account_id IN (?, ?)")) {

            history.setString(1, firstId);
            history.setString(2, secondId);
            history.executeUpdate();

            accounts.setInt(1, accountA);
            accounts.setInt(2, accountB);
            accounts.executeUpdate();
        }
    }
}