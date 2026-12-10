USE banking_transaction_benchmark;

-- 1. Look up one transaction by its primary key.
EXPLAIN
SELECT transaction_id, transaction_type, amount, status
FROM bank_transaction
WHERE transaction_id = 'SIM-42-16';

-- 2. Analyze business rejections and technical failures grouped by reason.
EXPLAIN
SELECT 'REJECTED' AS status,
       outcome_reason AS reason,
       COUNT(*) AS occurrence_count
FROM bank_transaction
WHERE status = 'REJECTED'
GROUP BY outcome_reason

UNION ALL

SELECT 'FAILED' AS status,
       failure_reason AS reason,
       COUNT(*) AS occurrence_count
FROM failed_transaction
GROUP BY failure_reason

ORDER BY status, occurrence_count DESC, reason;

-- 3. Get the 20 most recent outgoing requests for account 2045.
EXPLAIN
SELECT transaction_id, created_at, transaction_type, amount, status
FROM bank_transaction
WHERE source_account_id = 2045
ORDER BY created_at DESC, transaction_id DESC
LIMIT 20;