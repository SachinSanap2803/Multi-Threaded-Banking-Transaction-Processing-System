package com.banking.controller;

import com.banking.TransactionRepository;
import com.banking.TransactionRequest;
import com.banking.exception.AccountNotFoundException;
import com.banking.exception.DuplicateTransactionException;
import com.banking.exception.InsufficientBalanceException;
import com.banking.exception.InvalidTransactionException;
import com.banking.repository.TransactionHistoryRepository.HistoryEntry;
import com.banking.service.TransactionHistoryService;
import com.banking.service.TransactionSubmissionService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private static final int DEMO_CUSTOMER_ID = 1;

    private final TransactionSubmissionService submissionService;
    private final TransactionHistoryService historyService;

    public TransactionController(
            TransactionSubmissionService submissionService,
            TransactionHistoryService historyService) {

        this.submissionService = submissionService;
        this.historyService = historyService;
    }

    public record TransactionResponse(
            String transactionId,
            String status,
            String message) {
    }

    @GetMapping
    public List<HistoryEntry> getRecentTransactions()
            throws SQLException {

        return historyService.getRecentTransactions(DEMO_CUSTOMER_ID);
    }

    @PostMapping
    public ResponseEntity<TransactionResponse> submit(
            @RequestBody TransactionRequest request) {

        String id = request.transactionId();

        try {
            TransactionRepository.Outcome outcome =
                    submissionService.submit(DEMO_CUSTOMER_ID, request);

            return switch (outcome) {

                case SUCCESS -> response(
                        HttpStatus.OK,
                        id,
                        "SUCCESS",
                        "Transaction completed.");

                case REJECTED -> response(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        id,
                        "REJECTED",
                        "Transaction rejected. Check the transaction history for the reason.");

                case FAILED -> response(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        id,
                        "FAILED",
                        "Transaction failed. Check the transaction history.");
            };

        } catch (DuplicateTransactionException e) {

            return response(
                    HttpStatus.CONFLICT,
                    id,
                    "DUPLICATE",
                    "This transaction ID already exists. Check its original outcome.");

        } catch (InvalidTransactionException e) {

            return response(
                    HttpStatus.BAD_REQUEST,
                    id,
                    "INVALID",
                    e.getMessage());

        } catch (InsufficientBalanceException e) {

            return response(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    id,
                    "REJECTED",
                    "Insufficient balance.");

        } catch (AccountNotFoundException e) {

            return response(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    id,
                    "REJECTED",
                    "The selected account is unavailable.");

        } catch (RejectedExecutionException e) {

            return response(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    id,
                    "BUSY",
                    "The queue is full. Retry with the same transaction ID.");

        } catch (IllegalArgumentException e) {

            return response(
                    HttpStatus.BAD_REQUEST,
                    id,
                    "INVALID",
                    "Invalid transaction details.");

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            return response(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    id,
                    "UNCONFIRMED",
                    "Could not confirm the outcome. Keep this transaction ID for lookup.");

        } catch (SQLException e) {

            return response(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    id,
                    "UNCONFIRMED",
                    "Could not confirm the outcome. Keep this transaction ID for lookup.");
        }
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<TransactionResponse> handleInvalidRequest(
            HttpMessageNotReadableException e) {

        return response(
                HttpStatus.BAD_REQUEST,
                null,
                "INVALID",
                "Invalid transaction request. Check the submitted fields.");
    }

    @ExceptionHandler(SQLException.class)
    public ResponseEntity<TransactionResponse> handleDatabaseError(
            SQLException e) {

        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                null,
                "ERROR",
                "Transaction history is temporarily unavailable.");
    }

    private static ResponseEntity<TransactionResponse> response(
            HttpStatus httpStatus,
            String id,
            String status,
            String message) {

        return ResponseEntity.status(httpStatus)
                .body(new TransactionResponse(id, status, message));
    }
}