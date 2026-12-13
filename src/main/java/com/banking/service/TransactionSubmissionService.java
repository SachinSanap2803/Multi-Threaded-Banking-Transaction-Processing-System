package com.banking.service;

import com.banking.TransactionDispatcher;
import com.banking.TransactionProcessor;
import com.banking.TransactionRepository;
import com.banking.TransactionRequest;
import com.banking.exception.InvalidTransactionException;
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

    public TransactionRepository.Outcome submit(
            int customerId, TransactionRequest request)
            throws SQLException, InterruptedException {

        if (request == null) {
            throw new InvalidTransactionException(
                    "Transaction request is required.");
        }

        Future<TransactionRepository.Outcome> pending =
                processor.submit(() -> {

                    List<AccountSummary> accounts =
                            accountService.getAccountsForCustomer(customerId);

                    // Verify ownership of the selected accounts.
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

            // Preserve custom transaction exceptions.
            if (cause instanceof RuntimeException runtimeError) {
                throw runtimeError;
            }

            throw new IllegalStateException(
                    "Transaction worker failed.", cause);
        }
    }

    private static void checkSelectedAccount(
            Integer accountId, List<AccountSummary> accounts) {

        // Deposits require a destination and withdrawals require a source.
        if (accountId == null) {
            return;
        }

        boolean belongsToCustomer = accounts.stream()
                .anyMatch(account -> accountId.equals(account.accountId()));

        if (!belongsToCustomer) {
            throw new InvalidTransactionException(
                    "The selected account is unavailable for this customer.");
        }
    }
}