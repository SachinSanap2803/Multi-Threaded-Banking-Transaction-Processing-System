package com.banking;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class TransferServiceTest {

    @Test
    void duplicateTransactionIdMovesMoneyOnlyOnce() throws SQLException {
        try (Connection connection = DatabaseConnection.open()) {
            createTestTables(connection);

            String transactionId = "TEST-TRANSFER-001";
            BigDecimal amount = new BigDecimal("3000.00");

            // First request succeeds.
            TransferService.transfer(connection, transactionId, 9001, 9002, amount);

            // Retry the exact same request.
            IllegalArgumentException error = assertThrows(
                    IllegalArgumentException.class,
                    () -> TransferService.transfer(
                            connection, transactionId, 9001, 9002, amount)
            );

            assertEquals("Duplicate transaction ID: " + transactionId, error.getMessage());
            assertEquals(new BigDecimal("7000.00"), readBalance(connection, 9001));
            assertEquals(new BigDecimal("5000.00"), readBalance(connection, 9002));

            // The original successful history entry must still be the only one.
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery(
                         "SELECT transaction_id, status FROM bank_transaction")) {
                assertTrue(rows.next(), "Expected a transaction history entry");
                assertEquals(transactionId, rows.getString("transaction_id"));
                assertEquals("SUCCESS", rows.getString("status"));
                assertFalse(rows.next(), "Found an extra transaction history entry");
            }
        }
    }

    @Test
    void failedCreditRollsBackDebit() throws SQLException {
        try (Connection connection = DatabaseConnection.open()) {
            createTestTables(connection);

            // Introduce a test-only constraint to simulate credit failure.
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                    ALTER TABLE account
                    ADD CONSTRAINT test_credit_limit
                    CHECK (account_id <> 9002 OR balance <= 2500.00)
                    """);
            }

            String transactionId = "TEST-ROLLBACK-001";

            SQLException error = assertThrows(SQLException.class, () ->
                    TransferService.transfer(
                            connection,
                            transactionId,
                            9001,
                            9002,
                            new BigDecimal("1000.00")));

            assertEquals(3819, error.getErrorCode(),
                    "Expected a MySQL check constraint violation");

            // Verify that the debit was rolled back.
            assertEquals(new BigDecimal("10000.00"),
                    readBalance(connection, 9001));

            assertEquals(new BigDecimal("2000.00"),
                    readBalance(connection, 9002));

            // Verify that transaction registration was rolled back.
            String sql = """
                SELECT COUNT(*)
                FROM bank_transaction
                WHERE transaction_id = ?
                """;

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, transactionId);

                try (ResultSet row = statement.executeQuery()) {
                    assertTrue(row.next());
                    assertEquals(0, row.getInt(1));
                }
            }
        }
    }

    @ParameterizedTest(name = "Transfer from {0} to {1} of {2}")
    @CsvSource({
            "9001, 9002, 0.00, Amount must be greater than zero.",
            "9001, 9002, -500.00, Amount must be greater than zero.",
            "9001, 9001, 500.00, Choose two different accounts.",
            "9999, 9002, 500.00, Account 9999 was not found.",
            "9001, 9999, 500.00, Account 9999 was not found.",
            "9001, 9002, 10000.01, Insufficient balance."
    })
    void invalidTransferIsRejected(int sourceId,
                                   int destinationId,
                                   String amount,
                                   String expectedReason) throws SQLException {

        try (Connection connection = DatabaseConnection.open()) {
            createTestTables(connection);

            String transactionId = "TEST-VALIDATION-001";

            TransactionRepository.Outcome result =
                    TransferService.transferForProcessing(
                            connection,
                            transactionId,
                            sourceId,
                            destinationId,
                            new BigDecimal(amount));

            assertEquals(TransactionRepository.Outcome.REJECTED, result);

            assertEquals(new BigDecimal("10000.00"),
                    readBalance(connection, 9001));

            assertEquals(new BigDecimal("2000.00"),
                    readBalance(connection, 9002));

            assertRejectedHistory(connection, transactionId, expectedReason);
        }
    }

    @ParameterizedTest(name = "Reject transfer with inactive account {0}")
    @CsvSource({
            "9001",
            "9002"
    })
    void inactiveAccountRejectsTransfer(int inactiveAccountId)
            throws SQLException {

        try (Connection connection = DatabaseConnection.open()) {
            createTestTables(connection);

            String sql =
                    "UPDATE account SET status = 'INACTIVE' WHERE account_id = ?";

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, inactiveAccountId);
                assertEquals(1, statement.executeUpdate());
            }

            String transactionId = "TEST-INACTIVE-001";

            TransactionRepository.Outcome result =
                    TransferService.transferForProcessing(
                            connection,
                            transactionId,
                            9001,
                            9002,
                            new BigDecimal("500.00"));

            assertEquals(TransactionRepository.Outcome.REJECTED, result);

            assertEquals(new BigDecimal("10000.00"),
                    readBalance(connection, 9001));

            assertEquals(new BigDecimal("2000.00"),
                    readBalance(connection, 9002));

            assertRejectedHistory(
                    connection,
                    transactionId,
                    "Account " + inactiveAccountId + " is inactive.");
        }
    }

    private static void createTestTables(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                CREATE TEMPORARY TABLE account (
                    account_id INT PRIMARY KEY,
                    customer_id INT NOT NULL,
                    balance DECIMAL(15, 2) NOT NULL,
                    status ENUM('ACTIVE', 'INACTIVE') NOT NULL
                ) ENGINE = InnoDB
                """);

            statement.executeUpdate("""
                CREATE TEMPORARY TABLE bank_transaction (
                    transaction_id VARCHAR(64) PRIMARY KEY,
                    transaction_type ENUM('DEPOSIT', 'WITHDRAWAL', 'TRANSFER') NOT NULL,
                    source_account_id INT,
                    destination_account_id INT,
                    amount DECIMAL(15, 2) NOT NULL,
                    status ENUM('PENDING', 'SUCCESS', 'REJECTED', 'FAILED')
                        NOT NULL DEFAULT 'PENDING',
                    outcome_reason VARCHAR(255),
                    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                    completed_at TIMESTAMP(6) NULL
                ) ENGINE = InnoDB
                """);

            statement.executeUpdate("""
                INSERT INTO account (account_id, customer_id, balance, status)
                VALUES (9001, 1, 10000.00, 'ACTIVE'),
                       (9002, 1,  2000.00, 'ACTIVE')
                """);
        }
    }

    private static BigDecimal readBalance(Connection connection, int accountId)
            throws SQLException {
        String sql = "SELECT balance FROM account WHERE account_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);

            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Missing test account " + accountId);
                return row.getBigDecimal("balance");
            }
        }
    }

    private static void assertRejectedHistory(Connection connection,
                                              String transactionId,
                                              String expectedReason)
            throws SQLException {

        String sql = """
            SELECT transaction_type, status, outcome_reason
            FROM bank_transaction
            WHERE transaction_id = ?
            """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);

            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Missing transaction history");

                assertEquals("TRANSFER",
                        row.getString("transaction_type"));

                assertEquals("REJECTED",
                        row.getString("status"));

                assertEquals(expectedReason,
                        row.getString("outcome_reason"));

                assertFalse(row.next(),
                        "Duplicate transaction history found");
            }
        }
    }
}