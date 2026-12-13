package com.banking.service;

import com.banking.TransactionDispatcher;
import com.banking.TransactionProcessor;
import com.banking.TransactionRepository;
import com.banking.TransactionRequest;
import com.banking.exception.DuplicateTransactionException;
import com.banking.exception.InvalidTransactionException;
import com.banking.repository.AccountRepository.AccountSummary;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TransactionSubmissionServiceTest {

    private TransactionProcessor processor;
    private AccountService accountService;
    private TransactionSubmissionService submissionService;

    private static final int CUSTOMER_ID = 1;

    private static final TransactionRequest REQUEST =
            TransactionRequest.transfer(
                    "TEST-SUBMISSION-001",
                    1001,
                    1002,
                    new BigDecimal("500.00"));

    @BeforeEach
    void setUp() {
        processor = mock(TransactionProcessor.class);
        accountService = mock(AccountService.class);

        submissionService = new TransactionSubmissionService(
                processor, accountService);
    }

    private void executeWorkerImmediately() {
        when(processor.submit(any())).thenAnswer(invocation -> {

            Callable<TransactionRepository.Outcome> task =
                    invocation.getArgument(0);

            FutureTask<TransactionRepository.Outcome> future =
                    new FutureTask<>(task);

            future.run();

            return future;
        });
    }

    private AccountSummary account(int accountId) {
        AccountSummary account = mock(AccountSummary.class);

        when(account.accountId()).thenReturn(accountId);

        return account;
    }

    @Test
    void validTransferReturnsSuccess() throws Exception {
        executeWorkerImmediately();

        AccountSummary source = account(1001);
        AccountSummary destination = account(1002);

        when(accountService.getAccountsForCustomer(CUSTOMER_ID))
                .thenReturn(List.of(source, destination));

        try (MockedStatic<TransactionDispatcher> dispatcher =
                     mockStatic(TransactionDispatcher.class)) {

            dispatcher.when(() -> TransactionDispatcher.execute(REQUEST))
                    .thenReturn(TransactionRepository.Outcome.SUCCESS);

            TransactionRepository.Outcome result =
                    submissionService.submit(CUSTOMER_ID, REQUEST);

            assertEquals(TransactionRepository.Outcome.SUCCESS, result);

            dispatcher.verify(() -> TransactionDispatcher.execute(REQUEST));
        }
    }

    @Test
    void nullRequestIsRejected() {
        InvalidTransactionException error = assertThrows(
                InvalidTransactionException.class,
                () -> submissionService.submit(CUSTOMER_ID, null));

        assertEquals("Transaction request is required.",
                error.getMessage());

        verifyNoInteractions(processor, accountService);
    }

    @Test
    void unauthorizedSourceAccountIsRejected() throws SQLException {
        executeWorkerImmediately();

        AccountSummary destination = account(1002);

        when(accountService.getAccountsForCustomer(CUSTOMER_ID))
                .thenReturn(List.of(destination));

        try (MockedStatic<TransactionDispatcher> dispatcher =
                     mockStatic(TransactionDispatcher.class)) {

            InvalidTransactionException error = assertThrows(
                    InvalidTransactionException.class,
                    () -> submissionService.submit(CUSTOMER_ID, REQUEST));

            assertEquals(
                    "The selected account is unavailable for this customer.",
                    error.getMessage());

            dispatcher.verifyNoInteractions();
        }
    }

    @Test
    void unauthorizedDestinationAccountIsRejected() throws SQLException {
        executeWorkerImmediately();

        AccountSummary source = account(1001);

        when(accountService.getAccountsForCustomer(CUSTOMER_ID))
                .thenReturn(List.of(source));

        try (MockedStatic<TransactionDispatcher> dispatcher =
                     mockStatic(TransactionDispatcher.class)) {

            InvalidTransactionException error = assertThrows(
                    InvalidTransactionException.class,
                    () -> submissionService.submit(CUSTOMER_ID, REQUEST));

            assertEquals(
                    "The selected account is unavailable for this customer.",
                    error.getMessage());

            dispatcher.verifyNoInteractions();
        }
    }

    @Test
    void databaseExceptionIsPropagated() throws SQLException {
        executeWorkerImmediately();

        SQLException failure =
                new SQLException("Simulated database failure");

        when(accountService.getAccountsForCustomer(CUSTOMER_ID))
                .thenThrow(failure);

        SQLException error = assertThrows(
                SQLException.class,
                () -> submissionService.submit(CUSTOMER_ID, REQUEST));

        assertSame(failure, error);
    }

    @Test
    void duplicateTransactionExceptionIsPropagated() throws SQLException {
        executeWorkerImmediately();

        AccountSummary source = account(1001);
        AccountSummary destination = account(1002);

        when(accountService.getAccountsForCustomer(CUSTOMER_ID))
                .thenReturn(List.of(source, destination));

        DuplicateTransactionException failure =
                new DuplicateTransactionException(REQUEST.transactionId());

        try (MockedStatic<TransactionDispatcher> dispatcher =
                     mockStatic(TransactionDispatcher.class)) {

            dispatcher.when(() -> TransactionDispatcher.execute(REQUEST))
                    .thenThrow(failure);

            DuplicateTransactionException error = assertThrows(
                    DuplicateTransactionException.class,
                    () -> submissionService.submit(CUSTOMER_ID, REQUEST));

            assertSame(failure, error);
        }
    }

    @Test
    void fullQueueRejectsSubmission() {
        when(processor.submit(any()))
                .thenThrow(new RejectedExecutionException(
                        "Transaction queue is full."));

        assertThrows(
                RejectedExecutionException.class,
                () -> submissionService.submit(CUSTOMER_ID, REQUEST));

        verifyNoInteractions(accountService);
    }
}