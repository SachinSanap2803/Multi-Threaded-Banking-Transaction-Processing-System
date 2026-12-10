package com.banking.service;

import com.banking.TransactionDispatcher;
import com.banking.TransactionProcessor;
import com.banking.TransactionRepository;
import com.banking.TransactionRequest;
import com.banking.repository.AccountRepository.AccountSummary;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

@Service
public class TransactionSubmissionService {

    private final TransactionProcessor processor;
    private final AccountService accountService;

    public TransactionSubmissionService(TransactionProcessor processor,
                                        AccountService accountService) {
        this.processor = processor;
        this.accountService = accountService;
    }

    public TransactionRepository.Outcome submit(int customerId, TransactionRequest request)
            throws SQLException, InterruptedException {

        Future<TransactionRepository.Outcome> pending = processor.submit(() -> {
            List<AccountSummary> accounts = accountService.getAccountsForCustomer(customerId);

            checkSelectedAccount(request.sourceAccountId(), accounts);
            checkSelectedAccount(request.destinationAccountId(), accounts);

            return TransactionDispatcher.execute(request);
        });

        try {
            return pending.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();

            if (cause instanceof SQLException sqlError) {
                throw sqlError;
            }
            if (cause instanceof RuntimeException runtimeError) {
                throw runtimeError;
            }
            throw new IllegalStateException("Transaction worker failed.", cause);
        }
    }

    private static void checkSelectedAccount(Integer accountId, List<AccountSummary> accounts) {
        // Deposits use only the destination; withdrawals use only the source.
        if (accountId == null) {
            return;
        }

        boolean belongsToCustomer = accounts.stream()
                .anyMatch(account -> account.accountId() == accountId);

        if (!belongsToCustomer) {
            throw new IllegalArgumentException(
                    "The selected account is unavailable for this customer.");
        }
    }
}