package com.banking.controller;

import com.banking.TransactionRepository.Outcome;
import com.banking.TransactionRequest;
import com.banking.repository.TransactionHistoryRepository;
import com.banking.service.TransactionHistoryService;
import com.banking.service.TransactionSubmissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.banking.exception.DuplicateTransactionException;

import com.banking.exception.AccountNotFoundException;
import com.banking.exception.InsufficientBalanceException;
import com.banking.exception.InvalidTransactionException;

import java.sql.SQLException;
import java.util.concurrent.RejectedExecutionException;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;


import java.time.Instant;


class TransactionControllerTest {

    private static final String ID = "WEB-TEST-001";
    private static final TransactionRequest REQUEST =
            TransactionRequest.transfer(ID, 1001, 1002, new BigDecimal("500.00"));

    // The React form sends the amount as a string.
    private static final String BODY = """
            {
              "transactionId": "WEB-TEST-001",
              "type": "TRANSFER",
              "sourceAccountId": 1001,
              "destinationAccountId": 1002,
              "amount": "500.00"
            }
            """;

    private TransactionSubmissionService submissionService;
    private TransactionHistoryService historyService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        submissionService = mock(TransactionSubmissionService.class);
        historyService = mock(TransactionHistoryService.class);

        mvc = MockMvcBuilders.standaloneSetup(
                new TransactionController(submissionService, historyService)
        ).build();
    }

    @Test
    void successfulTransferReturns200() throws Exception {
        when(submissionService.submit(1, REQUEST)).thenReturn(Outcome.SUCCESS);

        assertTransferResponse(200, "SUCCESS");
    }

    @Test
    void rejectedTransferReturns422() throws Exception {
        when(submissionService.submit(1, REQUEST)).thenReturn(Outcome.REJECTED);

        assertTransferResponse(422, "REJECTED");
    }

    @Test
    void duplicateTransactionIdReturns409() throws Exception {
        when(submissionService.submit(1, REQUEST))
                .thenThrow(new DuplicateTransactionException(ID));

        assertTransferResponse(409, "DUPLICATE");
    }

    @Test
    void returnsEmptyArrayWhenThereAreNoRecentTransactions() throws Exception {
        when(historyService.getRecentTransactions(anyInt())).thenReturn(List.of());

        mvc.perform(get("/api/transactions"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        verify(historyService).getRecentTransactions(anyInt());
    }

    @Test
    void returnsRecentTransferInTransactionHistory() throws Exception {
        var transfer = new TransactionHistoryRepository.HistoryEntry(
                "TEST-HISTORY-001", "TRANSFER", 1001, 1002,
                new BigDecimal("250.00"), "SUCCESS", "Transfer completed",
                Instant.parse("2026-12-10T10:00:00Z")
        );

        when(historyService.getRecentTransactions(anyInt()))
                .thenReturn(List.of(transfer));

        mvc.perform(get("/api/transactions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transactionId").value("TEST-HISTORY-001"))
                .andExpect(jsonPath("$[0].amount").value(250.0))
                .andExpect(jsonPath("$[0].status").value("SUCCESS"));
    }

    @Test
    void invalidTransactionReturns400() throws Exception {
        when(submissionService.submit(1, REQUEST))
                .thenThrow(new InvalidTransactionException(
                        "Invalid transaction details."));

        assertTransferResponse(400, "INVALID");
    }

    @Test
    void insufficientBalanceReturns422() throws Exception {
        when(submissionService.submit(1, REQUEST))
                .thenThrow(new InsufficientBalanceException());

        assertTransferResponse(422, "REJECTED");
    }

    @Test
    void accountNotFoundReturns422() throws Exception {
        when(submissionService.submit(1, REQUEST))
                .thenThrow(new AccountNotFoundException(9999));

        assertTransferResponse(422, "REJECTED");
    }

    @Test
    void fullTransactionQueueReturns503() throws Exception {
        when(submissionService.submit(1, REQUEST))
                .thenThrow(new RejectedExecutionException(
                        "Transaction queue is full."));

        assertTransferResponse(503, "BUSY");
    }

    @Test
    void databaseFailureReturnsUnconfirmed503() throws Exception {
        when(submissionService.submit(1, REQUEST))
                .thenThrow(new SQLException(
                        "Simulated database connection failure"));

        assertTransferResponse(503, "UNCONFIRMED");
    }

    @Test
    void malformedJsonReturns400() throws Exception {

        String invalidJson = """
            {
                "transactionId": "TEST-INVALID-001",
                "type": "TRANSFER",
                "amount":
            }
            """;

        mvc.perform(post("/api/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("INVALID"))
                .andExpect(jsonPath("$.message").value(
                        "Invalid transaction request. Check the submitted fields."));

        verifyNoInteractions(submissionService);
    }

    private void assertTransferResponse(int expectedHttpStatus, String expectedStatus)
            throws Exception {
        mvc.perform(post("/api/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().is(expectedHttpStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.transactionId").value(ID))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.message").isNotEmpty());

        verify(submissionService).submit(1, REQUEST);
    }
}