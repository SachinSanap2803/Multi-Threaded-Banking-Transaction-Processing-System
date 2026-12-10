START TRANSACTION;

DELETE FROM banking_transaction_benchmark.bank_transaction
WHERE transaction_id LIKE 'SIM-42-%';

UPDATE banking_transaction_benchmark.account
SET balance = 10000.00,
    status = 'ACTIVE'
WHERE account_id BETWEEN 2001 AND 2100;

COMMIT;

SELECT
    COUNT(*) AS benchmark_accounts,
    SUM(balance = 10000.00 AND status = 'ACTIVE') AS accounts_ready,
    SUM(balance) AS total_balance
FROM banking_transaction_benchmark.account
WHERE account_id BETWEEN 2001 AND 2100;

SELECT COUNT(*) AS remaining_transactions
FROM banking_transaction_benchmark.bank_transaction;