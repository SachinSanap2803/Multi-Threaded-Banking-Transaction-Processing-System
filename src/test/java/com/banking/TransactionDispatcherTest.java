package com.banking;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.mockito.MockedStatic;
import org.mockito.AdditionalAnswers;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TransactionDispatcherTest {

    @Test
    void transferReturnsSuccessThenRejectedWhenFundsRunLow() throws SQLException {
        int sourceId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -2);
        int destinationId = sourceId + 1;

        TransactionRequest first = TransactionRequest.transfer(
                UUID.randomUUID().toString(), sourceId, destinationId,
                new BigDecimal("3000.00"));

        TransactionRequest second = TransactionRequest.transfer(
                UUID.randomUUID().toString(), sourceId, destinationId,
                new BigDecimal("2000.00"));

        try (Connection setup = DatabaseConnection.open()) {
            createAccounts(setup, sourceId, destinationId);

            try {
                assertEquals(TransactionRepository.Outcome.SUCCESS,
                        TransactionDispatcher.execute(first));

                assertEquals(TransactionRepository.Outcome.REJECTED,
                        TransactionDispatcher.execute(second));

                assertBalance(setup, sourceId, "1000.00");
                assertBalance(setup, destinationId, "3500.00");
            } finally {
                removeTestData(setup, first, second);
            }
        }
    }

    @Test
    void destinationBalanceOverflowRejectsTransfer() throws SQLException {
        int sourceId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -2);
        int destinationId = sourceId + 1;

        String transactionId = UUID.randomUUID().toString();
        BigDecimal maximumBalance = new BigDecimal("9999999999999.99");

        TransactionRequest request = TransactionRequest.transfer(
                transactionId, sourceId, destinationId,
                new BigDecimal("1.00"));

        try (Connection setup = DatabaseConnection.open()) {
            createAccounts(setup, sourceId, destinationId);

            try {
                // Set the destination account to its maximum allowed balance.
                try (PreparedStatement statement = setup.prepareStatement(
                        "UPDATE account SET balance = ? WHERE account_id = ?")) {

                    statement.setBigDecimal(1, maximumBalance);
                    statement.setInt(2, destinationId);

                    assertEquals(1, statement.executeUpdate());
                }

                TransactionRepository.Outcome result =
                        TransactionDispatcher.execute(request);

                assertEquals(TransactionRepository.Outcome.REJECTED, result);

                // Verify both account balances.
                assertBalance(setup, sourceId, "4000.00");
                assertBalance(setup, destinationId,
                        maximumBalance.toPlainString());

                // Verify the rejection reason in transaction history.
                String historySql = """
                    SELECT transaction_type, status, outcome_reason
                    FROM bank_transaction
                    WHERE transaction_id = ?
                    """;

                try (PreparedStatement statement =
                             setup.prepareStatement(historySql)) {

                    statement.setString(1, transactionId);

                    try (ResultSet row = statement.executeQuery()) {
                        assertTrue(row.next(), "Missing transaction history");

                        assertEquals("TRANSFER",
                                row.getString("transaction_type"));

                        assertEquals("REJECTED",
                                row.getString("status"));

                        assertEquals(
                                "Transfer would exceed the maximum destination account balance.",
                                row.getString("outcome_reason"));

                        assertFalse(row.next(),
                                "Duplicate transaction history found");
                    }
                }

                // Business rejection should not create a database failure record.
                String failureSql = """
                    SELECT COUNT(*)
                    FROM failed_transaction
                    WHERE transaction_id = ?
                    """;

                try (PreparedStatement statement =
                             setup.prepareStatement(failureSql)) {

                    statement.setString(1, transactionId);

                    try (ResultSet row = statement.executeQuery()) {
                        assertTrue(row.next());
                        assertEquals(0, row.getInt(1));
                    }
                }

            } finally {
                try (PreparedStatement failures = setup.prepareStatement(
                        "DELETE FROM failed_transaction WHERE transaction_id = ?")) {

                    failures.setString(1, transactionId);
                    failures.executeUpdate();

                } finally {
                    removeTestData(setup, request, request);
                }
            }
        }
    }

    @Test
    void databaseCreditFailureRollsBackTransfer() throws SQLException {
        int sourceId = ThreadLocalRandom.current().nextInt(-1_000_000_000, -2);
        int destinationId = sourceId + 1;
        String transactionId = UUID.randomUUID().toString();

        TransactionRequest request = TransactionRequest.transfer(
                transactionId, sourceId, destinationId,
                new BigDecimal("500.00"));

        try (Connection setup = DatabaseConnection.open()) {
            createAccounts(setup, sourceId, destinationId);

            try (Connection realConnection = DatabaseConnection.open()) {
                Connection testConnection = mock(
                        Connection.class,
                        AdditionalAnswers.delegatesTo(realConnection));

                AtomicInteger updateCount = new AtomicInteger();

                String updateSql =
                        "UPDATE account SET balance = balance + ? WHERE account_id = ?";

                doAnswer(invocation -> {
                    if (updateCount.incrementAndGet() == 2) {
                        // Verify that the debit happened before the credit failed.
                        assertBalance(realConnection, sourceId, "3500.00");

                        throw new SQLException(
                                "Simulated credit failure", "HY000", 1644);
                    }

                    return realConnection.prepareStatement(updateSql);
                }).when(testConnection).prepareStatement(updateSql);

                try (MockedStatic<DatabaseConnection> database =
                             mockStatic(DatabaseConnection.class)) {

                    database.when(DatabaseConnection::open)
                            .thenReturn(testConnection)
                            .thenCallRealMethod();

                    SQLException error = assertThrows(
                            SQLException.class,
                            () -> TransactionDispatcher.execute(request));

                    assertEquals(1644, error.getErrorCode());
                    assertEquals(2, updateCount.get());

                    verify(testConnection).rollback();
                    verify(testConnection, never()).commit();
                }

                // Both balances must be restored after rollback.
                assertBalance(setup, sourceId, "4000.00");
                assertBalance(setup, destinationId, "500.00");

                String historySql =
                        "SELECT COUNT(*) FROM bank_transaction WHERE transaction_id = ?";

                try (PreparedStatement statement = setup.prepareStatement(historySql)) {
                    statement.setString(1, transactionId);

                    try (ResultSet row = statement.executeQuery()) {
                        assertTrue(row.next());
                        assertEquals(0, row.getInt(1));
                    }
                }

                String failureSql = """
                    SELECT transaction_type, failure_stage, vendor_error_code, sql_state,
                           source_account_id, destination_account_id, amount, duration_ms
                    FROM failed_transaction
                    WHERE transaction_id = ?
                    """;

                try (PreparedStatement statement = setup.prepareStatement(failureSql)) {
                    statement.setString(1, transactionId);

                    try (ResultSet row = statement.executeQuery()) {
                        assertTrue(row.next(), "Missing transfer failure record");
                        assertEquals("TRANSFER", row.getString("transaction_type"));
                        assertEquals("PROCESS", row.getString("failure_stage"));
                        assertEquals(1644, row.getInt("vendor_error_code"));
                        assertEquals("HY000", row.getString("sql_state"));
                        assertEquals(request.sourceAccountId(),
                                row.getObject("source_account_id", Integer.class));
                        assertEquals(request.destinationAccountId(),
                                row.getObject("destination_account_id", Integer.class));
                        assertEquals(request.amount(), row.getBigDecimal("amount"));

                        // A simulated failure may occur in less than one millisecond.
                        long durationMs = row.getLong("duration_ms");
                        assertFalse(row.wasNull(), "Missing transfer failure duration");
                        assertTrue(durationMs >= 0, "Negative transfer failure duration");
                        assertFalse(row.next(), "Expected exactly one transfer failure record");
                    }
                }

            } finally {
                try (PreparedStatement failures = setup.prepareStatement(
                        "DELETE FROM failed_transaction WHERE transaction_id = ?")) {

                    failures.setString(1, transactionId);
                    failures.executeUpdate();

                } finally {
                    removeTestData(setup, request, request);
                }
            }
        }
    }

    private static void createAccounts(Connection connection, int sourceId,
                                       int destinationId) throws SQLException {
        String sql = """
                INSERT INTO account (account_id, customer_id, balance, status)
                VALUES (?, 1, 4000.00, 'ACTIVE'),
                       (?, 1,  500.00, 'ACTIVE')
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, sourceId);
            statement.setInt(2, destinationId);
            statement.executeUpdate();
        }
    }

    private static void assertBalance(Connection connection, int accountId,
                                      String expected) throws SQLException {
        String sql = "SELECT balance FROM account WHERE account_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Missing test account " + accountId);
                assertEquals(new BigDecimal(expected), row.getBigDecimal("balance"));
            }
        }
    }

    private static void removeTestData(Connection connection, TransactionRequest first,
                                       TransactionRequest second) throws SQLException {
        try (PreparedStatement history = connection.prepareStatement(
                "DELETE FROM bank_transaction WHERE transaction_id IN (?, ?)");
             PreparedStatement accounts = connection.prepareStatement(
                     "DELETE FROM account WHERE account_id IN (?, ?)")) {
            history.setString(1, first.transactionId());
            history.setString(2, second.transactionId());
            history.executeUpdate();

            accounts.setInt(1, first.sourceAccountId());
            accounts.setInt(2, first.destinationAccountId());
            accounts.executeUpdate();
        }
    }
}