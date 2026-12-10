package com.banking;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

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

            // Fill the destination account to the maximum for DECIMAL(15, 2).
            BigDecimal maximumBalance = new BigDecimal("9999999999999.99");
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE account SET balance = ? WHERE account_id = 9002")) {
                statement.setBigDecimal(1, maximumBalance);
                assertEquals(1, statement.executeUpdate());
            }

            // The source can pay Rs. 1, but the destination cannot hold another rupee.
            SQLException error = assertThrows(SQLException.class, () ->
                    TransferService.transfer(connection, "TEST-ROLLBACK-001",
                            9001, 9002, new BigDecimal("1.00")));

            assertEquals(1264, error.getErrorCode(),
                    () -> "Expected an out-of-range balance. MySQL returned "
                            + error.getErrorCode() + ": " + error.getMessage());

            assertEquals(new BigDecimal("10000.00"), readBalance(connection, 9001),
                    "The debit should have been rolled back");
            assertEquals(maximumBalance, readBalance(connection, 9002),
                    "The destination balance should remain at its original value");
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
}