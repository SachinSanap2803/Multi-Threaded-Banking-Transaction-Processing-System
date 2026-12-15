package com.banking.service;

import com.banking.TransactionDispatcher;
import com.banking.TransactionProcessor;
import com.banking.TransactionRepository;
import com.banking.TransactionRequest;
import com.banking.exception.InvalidTransactionException;
import com.banking.repository.AccountRepository.AccountSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Service
public class TransactionSubmissionService {

    private static final Logger LOG = LoggerFactory.getLogger(TransactionSubmissionService.class);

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
                            loadAccounts(customerId, request);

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

    private List<AccountSummary> loadAccounts(int customerId, TransactionRequest request)
            throws SQLException {
        long startedAt = System.nanoTime();
        try {
            return accountService.getAccountsForCustomer(customerId);
        } catch (SQLException failure) {
            // Ownership is unverified. Keep this lookup out of customer history.
            var event = LOG.atError()
                    .addKeyValue("transactionId", request.transactionId())
                    .addKeyValue("operation", request.type().name())
                    .addKeyValue("stage", "ACCOUNT_LOOKUP")
                    .addKeyValue("result", "FAILED")
                    .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - startedAt))
                    .addKeyValue("errorCategory", failure.getClass().getSimpleName())
                    .addKeyValue("sqlState", failure.getSQLState())
                    .addKeyValue("vendorCode", failure.getErrorCode());

            if (request.sourceAccountId() != null) {
                event.addKeyValue("sourceAccount", maskAccount(request.sourceAccountId()));
            }
            if (request.destinationAccountId() != null) {
                event.addKeyValue("destinationAccount", maskAccount(request.destinationAccountId()));
            }
            event.log("Account ownership lookup failed before transaction dispatch.");
            throw failure;
        }
    }

    private static String maskAccount(int accountId) {
        return String.format(Locale.ROOT, "***%02d", Math.abs((long) accountId % 100));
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