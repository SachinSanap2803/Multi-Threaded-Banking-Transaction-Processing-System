USE banking_transaction_benchmark;

-- 1. Look up a transaction using its primary key.
EXPLAIN
SELECT transaction_id,
       transaction_type,
       amount,
       status
FROM bank_transaction
WHERE transaction_id = 'SIM-42-16';


-- 2. Analyze business rejections and technical attempts.
-- Commit failures are classified as UNKNOWN because
-- the final transaction outcome may be unconfirmed.
EXPLAIN
SELECT 'REJECTED' AS status,
       outcome_reason AS reason,
       COUNT(*) AS occurrence_count
FROM bank_transaction
WHERE status = 'REJECTED'
GROUP BY outcome_reason

UNION ALL

SELECT CASE
           WHEN failure_stage = 'COMMIT' THEN 'UNKNOWN'
           ELSE 'FAILED'
       END AS status,
       failure_reason AS reason,
       COUNT(*) AS occurrence_count
FROM failed_transaction
GROUP BY CASE
             WHEN failure_stage = 'COMMIT' THEN 'UNKNOWN'
             ELSE 'FAILED'
         END,
         failure_reason

ORDER BY status, occurrence_count DESC, reason;


-- 3. Retrieve the 20 most recent outgoing transactions
-- for a specific account using the composite index.
EXPLAIN
SELECT transaction_id,
       created_at,
       transaction_type,
       amount,
       status
FROM bank_transaction
WHERE source_account_id = 2045
ORDER BY created_at DESC, transaction_id DESC
LIMIT 20;