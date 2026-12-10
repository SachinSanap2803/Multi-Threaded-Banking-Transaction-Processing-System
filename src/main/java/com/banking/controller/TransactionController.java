package com.banking.controller;

import com.banking.TransactionRepository;
import com.banking.TransactionRequest;
import com.banking.service.TransactionSubmissionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.concurrent.RejectedExecutionException;

import com.banking.repository.TransactionHistoryRepository.HistoryEntry;
import com.banking.service.TransactionHistoryService;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private static final int DEMO_CUSTOMER_ID = 1;

    private final TransactionSubmissionService submissionService;
    private final TransactionHistoryService historyService;

    public TransactionController(TransactionSubmissionService submissionService,
                                 TransactionHistoryService historyService) {
        this.submissionService = submissionService;
        this.historyService = historyService;
    }

    public record TransactionResponse(String transactionId, String status, String message) {
    }

    @GetMapping
    public List<HistoryEntry> getRecentTransactions() throws SQLException {
        return historyService.getRecentTransactions(DEMO_CUSTOMER_ID);
    }

    @PostMapping
    public ResponseEntity<TransactionResponse> submit(@RequestBody TransactionRequest request) {
        String id = request.transactionId();

        try {
            TransactionRepository.Outcome outcome =
                    submissionService.submit(DEMO_CUSTOMER_ID, request);

            return switch (outcome) {
                case SUCCESS -> response(HttpStatus.OK, id, "SUCCESS",
                        "Transaction completed.");
                case REJECTED -> response(HttpStatus.UNPROCESSABLE_ENTITY, id, "REJECTED",
                        "Transaction rejected. Check the transaction history for the reason.");
                case FAILED -> response(HttpStatus.INTERNAL_SERVER_ERROR, id, "FAILED",
                        "Transaction failed. Check the transaction history.");
            };

        } catch (RejectedExecutionException e) {
            return response(HttpStatus.SERVICE_UNAVAILABLE, id, "BUSY",
                    "The queue is full. Retry with the same transaction ID.");

        } catch (IllegalArgumentException e) {
            // The existing banking services use this message for duplicate IDs.
            if (("Duplicate transaction ID: " + id).equals(e.getMessage())) {
                return response(HttpStatus.CONFLICT, id, "DUPLICATE",
                        "This transaction ID already exists. Check its original outcome.");
            }
            return response(HttpStatus.BAD_REQUEST, id, "INVALID", e.getMessage());

        } catch (SQLException | InterruptedException e) {
            return response(HttpStatus.SERVICE_UNAVAILABLE, id, "UNCONFIRMED",
                    "Could not confirm the outcome. Keep this transaction ID for lookup.");
        }
    }

    private static ResponseEntity<TransactionResponse> response(
            HttpStatus httpStatus, String id, String status, String message) {
        return ResponseEntity.status(httpStatus)
                .body(new TransactionResponse(id, status, message));
    }
}