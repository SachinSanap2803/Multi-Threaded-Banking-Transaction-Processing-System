package com.banking;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostCommitCleanupTest {

    private static final int SOURCE_ID = 1001;
    private static final int DESTINATION_ID = 1002;

    private static final BigDecimal AMOUNT =
            new BigDecimal("500.00");

    @ParameterizedTest(name = "{0} preserves SUCCESS after cleanup failure")
    @EnumSource(value = TransactionRequest.Type.class,
            names = {"DEPOSIT", "WITHDRAWAL", "TRANSFER"})
    void successfulCommitPreservesOutcome(
            TransactionRequest.Type type) throws SQLException {

        verifyCleanupFailure(
                type,
                "ACTIVE",
                TransactionRepository.Outcome.SUCCESS);
    }

    @ParameterizedTest(name = "{0} preserves REJECTED after cleanup failure")
    @EnumSource(value = TransactionRequest.Type.class,
            names = {"DEPOSIT", "WITHDRAWAL", "TRANSFER"})
    void rejectedCommitPreservesOutcome(
            TransactionRequest.Type type) throws SQLException {

        verifyCleanupFailure(
                type,
                "INACTIVE",
                TransactionRepository.Outcome.REJECTED);
    }

    private void verifyCleanupFailure(
            TransactionRequest.Type type,
            String accountStatus,
            TransactionRepository.Outcome expectedOutcome)
            throws SQLException {

        String transactionId = UUID.randomUUID().toString();

        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet account = mock(ResultSet.class);

        when(connection.prepareStatement(anyString()))
                .thenReturn(statement);

        when(statement.executeQuery()).thenReturn(account);
        when(statement.executeUpdate()).thenReturn(1);

        when(account.next()).thenReturn(true);
        when(account.getString("status")).thenReturn(accountStatus);

        when(account.getBigDecimal("balance"))
                .thenReturn(new BigDecimal("10000.00"));

        // Simulate a connection cleanup failure.
        doThrow(new SQLException(
                "Simulated connection cleanup failure",
                "08006",
                1001))
                .when(connection).close();

        try (MockedStatic<DatabaseConnection> database =
                     mockStatic(DatabaseConnection.class);

             MockedStatic<TransactionRepository> repository =
                     mockStatic(TransactionRepository.class);

             MockedStatic<FailureRecorder> failureRecorder =
                     mockStatic(FailureRecorder.class)) {

            database.when(DatabaseConnection::open)
                    .thenReturn(connection);

            repository.when(() ->
                            TransactionRepository.registerDeposit(
                                    connection, transactionId,
                                    SOURCE_ID, AMOUNT))
                    .thenReturn(true);

            repository.when(() ->
                            TransactionRepository.registerWithdrawal(
                                    connection, transactionId,
                                    SOURCE_ID, AMOUNT))
                    .thenReturn(true);

            repository.when(() ->
                            TransactionRepository.registerTransfer(
                                    connection, transactionId,
                                    SOURCE_ID, DESTINATION_ID, AMOUNT))
                    .thenReturn(true);

            TransactionRepository.Outcome actualOutcome =
                    switch (type) {

                        case DEPOSIT -> DepositService.deposit(
                                transactionId, SOURCE_ID, AMOUNT);

                        case WITHDRAWAL -> WithdrawalService.withdraw(
                                transactionId, SOURCE_ID, AMOUNT);

                        case TRANSFER -> TransferService.transferForProcessing(
                                transactionId, SOURCE_ID,
                                DESTINATION_ID, AMOUNT);

                        default -> throw new AssertionError(
                                "Unexpected transaction type: " + type);
                    };

            // Verify that the original outcome is preserved.
            assertEquals(expectedOutcome, actualOutcome);

            // Verify that commit happened before cleanup.
            var executionOrder = inOrder(connection);
            executionOrder.verify(connection).commit();
            executionOrder.verify(connection).close();

            // A confirmed transaction should never be rolled back.
            verify(connection, never()).rollback();

            // Verify that the correct outcome was recorded.
            repository.verify(() ->
                    TransactionRepository.recordOutcome(
                            eq(connection),
                            eq(transactionId),
                            eq(expectedOutcome),
                            anyString()));

            // Cleanup errors must not create false failure records.
            failureRecorder.verifyNoInteractions();
        }
    }
}