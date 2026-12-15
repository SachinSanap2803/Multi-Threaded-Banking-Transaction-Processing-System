USE banking_transaction_benchmark;

START TRANSACTION;

-- Remove previous simulated failure records.
DELETE FROM banking_transaction_benchmark.failed_transaction
WHERE transaction_id LIKE 'SIM-42-%';

-- Remove previous simulated transaction records.
DELETE FROM banking_transaction_benchmark.bank_transaction
WHERE transaction_id LIKE 'SIM-42-%';

-- Restore benchmark accounts to their initial state.
UPDATE banking_transaction_benchmark.account
SET balance = 10000.00,
    status = 'ACTIVE'
WHERE account_id BETWEEN 2001 AND 2100;

COMMIT;

-- Verify account readiness.
SELECT
    COUNT(*) AS benchmark_accounts,
    SUM(balance = 10000.00 AND status = 'ACTIVE')
        AS accounts_ready,
    SUM(balance) AS total_balance
FROM banking_transaction_benchmark.account
WHERE account_id BETWEEN 2001 AND 2100;

-- Verify transaction history.
SELECT COUNT(*) AS remaining_transactions
FROM banking_transaction_benchmark.bank_transaction;

-- Verify failure history.
SELECT COUNT(*) AS remaining_failures
FROM banking_transaction_benchmark.failed_transaction;