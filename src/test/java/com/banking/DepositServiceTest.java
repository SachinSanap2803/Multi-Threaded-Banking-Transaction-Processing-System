package com.banking;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class DepositServiceTest {

    private static final BigDecimal DEPOSIT = new BigDecimal("500.00");

    @Test
    void duplicateDepositCreditsAccountOnlyOnce() throws SQLException {
        int accountId = newTestAccountId();
        String transactionId = UUID.randomUUID().toString();

        try (Connection connection = DatabaseConnection.open()) {
            createAccount(connection, accountId, "ACTIVE");
            try {
                assertEquals(TransactionRepository.Outcome.SUCCESS,
                        DepositService.deposit(transactionId, accountId, DEPOSIT));

                IllegalArgumentException error = assertThrows(
                        IllegalArgumentException.class,
                        () -> DepositService.deposit(transactionId, accountId, DEPOSIT));

                assertEquals("Duplicate transaction ID: " + transactionId, error.getMessage());
                assertBalance(connection, accountId, "4500.00");
                assertDepositHistory(connection, transactionId, accountId,
                        "SUCCESS", "Deposit completed");
            } finally {
                removeTestData(connection, transactionId, accountId);
            }
        }
    }

    @Test
    void inactiveAccountRejectsDeposit() throws SQLException {
        int accountId = newTestAccountId();
        String transactionId = UUID.randomUUID().toString();

        try (Connection connection = DatabaseConnection.open()) {
            createAccount(connection, accountId, "INACTIVE");
            try {
                assertEquals(TransactionRepository.Outcome.REJECTED,
                        DepositService.deposit(transactionId, accountId, DEPOSIT));

                assertBalance(connection, accountId, "4000.00");
                assertDepositHistory(connection, transactionId, accountId,
                        "REJECTED", "Account " + accountId + " is inactive.");
            } finally {
                removeTestData(connection, transactionId, accountId);
            }
        }
    }

    @Test
    void rejectsDepositToNonExistingAccount() throws SQLException {
        int accountId = newTestAccountId();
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
                assertEquals(TransactionRepository.Outcome.REJECTED,
                        DepositService.deposit(transactionId, accountId, DEPOSIT));

                assertDepositHistory(connection, transactionId, accountId,
                        "REJECTED", "Account " + accountId + " was not found.");
            } finally {
                removeTransactionRecords(connection, transactionId);
            }
        }
    }

    @ParameterizedTest(name = "Reject deposit amount {0}")
    @ValueSource(strings = {"0.00", "-500.00"})
    void rejectsNonPositiveDeposit(String value) throws SQLException {
        int accountId = newTestAccountId();
        String transactionId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal(value);

        try (Connection connection = DatabaseConnection.open()) {
            createAccount(connection, accountId, "ACTIVE");

            try {
                assertEquals(TransactionRepository.Outcome.REJECTED,
                        DepositService.deposit(transactionId, accountId, amount));

                assertBalance(connection, accountId, "4000.00");

                assertDepositHistory(connection, transactionId, accountId,
                        amount, "REJECTED",
                        "Deposit amount must be greater than zero.");
            } finally {
                removeTestData(connection, transactionId, accountId);
            }
        }
    }

    @Test
    void rejectsDepositExceedingMaximumBalance() throws SQLException {
        int accountId = newTestAccountId();
        String transactionId = UUID.randomUUID().toString();
        BigDecimal amount = new BigDecimal("9999999999999.99");

        try (Connection connection = DatabaseConnection.open()) {
            createAccount(connection, accountId, "ACTIVE");

            try {
                assertEquals(TransactionRepository.Outcome.REJECTED,
                        DepositService.deposit(transactionId, accountId, amount));

                assertBalance(connection, accountId, "4000.00");

                assertDepositHistory(connection, transactionId, accountId,
                        amount, "REJECTED",
                        "Deposit would exceed the maximum account balance.");
            } finally {
                removeTestData(connection, transactionId, accountId);
            }
        }
    }

    @ParameterizedTest(name = "{0} lock timeout rolls back and records one failure")
    @EnumSource(value = TransactionRequest.Type.class, names = {"DEPOSIT", "WITHDRAWAL"})
    void lockTimeoutRollsBackDepositAndRecordsFailure(TransactionRequest.Type type) throws SQLException {
        int accountId = newTestAccountId();
        String transactionId = UUID.randomUUID().toString();

        try (Connection setup = DatabaseConnection.open()) {
            createAccount(setup, accountId, "ACTIVE");

            try {
                BigDecimal amount = new BigDecimal("500.00");

                // The operation uses a separate connection and must wait for this lock.
                try (Connection locker = DatabaseConnection.open()) {
                    locker.setAutoCommit(false);
                    try {
                        String lockSql = "SELECT account_id FROM account WHERE account_id = ? FOR UPDATE";
                        try (PreparedStatement lock = locker.prepareStatement(lockSql)) {
                            lock.setInt(1, accountId);
                            try (ResultSet row = lock.executeQuery()) {
                                assertTrue(row.next(), "Test account must exist before locking it");
                            }
                        }

                        SQLException error = assertThrows(SQLException.class, () -> {
                            switch (type) {
                                case DEPOSIT -> DepositService.deposit(transactionId, accountId, amount);
                                case WITHDRAWAL -> WithdrawalService.withdraw(transactionId, accountId, amount);
                                default -> throw new AssertionError("Unexpected test operation: " + type);
                            }
                        });

                        assertEquals(1205, error.getErrorCode(), "Expected a MySQL lock timeout");
                    } finally {
                        locker.rollback(); // Release the test account lock.
                    }
                }

                assertBalance(setup, accountId, "4000.00");

                // Registration happened before the lock timeout. It must roll back too.
                String historySql = "SELECT COUNT(*) FROM bank_transaction WHERE transaction_id = ?";
                try (PreparedStatement history = setup.prepareStatement(historySql)) {
                    history.setString(1, transactionId);
                    try (ResultSet row = history.executeQuery()) {
                        assertTrue(row.next());
                        assertEquals(0, row.getInt(1), "A pending request survived rollback");
                    }
                }

                // The failure record must survive because it used a separate connection.
                String failureSql = """
                    SELECT transaction_type, failure_stage, vendor_error_code,
                           source_account_id, destination_account_id, amount, duration_ms
                    FROM failed_transaction
                    WHERE transaction_id = ?
                    """;
                try (PreparedStatement failure = setup.prepareStatement(failureSql)) {
                    failure.setString(1, transactionId);
                    try (ResultSet row = failure.executeQuery()) {
                        assertTrue(row.next(), "Missing failure record");
                        assertEquals(type.name(), row.getString("transaction_type"));
                        assertEquals("PROCESS", row.getString("failure_stage"));
                        assertEquals(1205, row.getInt("vendor_error_code"));
                        assertFailureDetails(row, type, accountId, amount);
                        assertFalse(row.next(), "Expected one failure record for this attempt");
                    }
                }
            } finally {
                removeTestData(setup, transactionId, accountId);
            }
        }
    }

    private static void assertFailureDetails(ResultSet row, TransactionRequest.Type type,
                                             int accountId, BigDecimal amount) throws SQLException {
        if (type == TransactionRequest.Type.DEPOSIT) {
            assertNull(row.getObject("source_account_id"));
            assertEquals(accountId, row.getInt("destination_account_id"));
        } else {
            assertEquals(accountId, row.getInt("source_account_id"));
            assertNull(row.getObject("destination_account_id"));
        }

        assertEquals(amount, row.getBigDecimal("amount"));
        long durationMs = row.getLong("duration_ms");
        assertFalse(row.wasNull(), "Missing failure duration");
        assertTrue(durationMs > 0, "A lock timeout should record positive elapsed time");
    }

    private static int newTestAccountId() {
        return ThreadLocalRandom.current().nextInt(-1_000_000_000, -1);
    }

    private static void createAccount(Connection connection, int accountId,
                                      String status) throws SQLException {
        String sql = """
                INSERT INTO account (account_id, customer_id, balance, status)
                VALUES (?, 1, 4000.00, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            statement.setString(2, status);
            statement.executeUpdate();
        }
    }

    private static void assertBalance(Connection connection, int accountId,
                                      String expectedBalance) throws SQLException {
        String sql = "SELECT balance FROM account WHERE account_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Test account is missing");
                assertEquals(new BigDecimal(expectedBalance), row.getBigDecimal("balance"));
            }
        }
    }

    private static void assertDepositHistory(Connection connection,
                                             String transactionId,
                                             int accountId,
                                             String status,
                                             String reason) throws SQLException {
        assertDepositHistory(connection, transactionId, accountId,
                DEPOSIT, status, reason);
    }

    private static void assertDepositHistory(Connection connection,
                                             String transactionId,
                                             int accountId,
                                             BigDecimal expectedAmount,
                                             String status,
                                             String reason) throws SQLException {
        String sql = """
            SELECT transaction_type, source_account_id, destination_account_id,
                   amount, status, outcome_reason
            FROM bank_transaction
            WHERE transaction_id = ?
            """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);

            try (ResultSet row = statement.executeQuery()) {
                assertTrue(row.next(), "Deposit history is missing");
                assertEquals("DEPOSIT", row.getString("transaction_type"));
                assertNull(row.getObject("source_account_id"));
                assertEquals(accountId, row.getInt("destination_account_id"));
                assertEquals(expectedAmount, row.getBigDecimal("amount"));
                assertEquals(status, row.getString("status"));
                assertEquals(reason, row.getString("outcome_reason"));
                assertFalse(row.next(), "Found an extra deposit history row");
            }
        }
    }

    private static void removeTransactionRecords(Connection connection,
                                                 String transactionId)
            throws SQLException {

        try (PreparedStatement failure = connection.prepareStatement(
                "DELETE FROM failed_transaction WHERE transaction_id = ?");
             PreparedStatement history = connection.prepareStatement(
                     "DELETE FROM bank_transaction WHERE transaction_id = ?")) {

            failure.setString(1, transactionId);
            failure.executeUpdate();

            history.setString(1, transactionId);
            history.executeUpdate();
        }
    }

    private static void removeTestData(Connection connection,
                                       String transactionId,
                                       int accountId) throws SQLException {

        removeTransactionRecords(connection, transactionId);

        try (PreparedStatement account = connection.prepareStatement(
                "DELETE FROM account WHERE account_id = ?")) {

            account.setInt(1, accountId);
            account.executeUpdate();
        }
    }
}