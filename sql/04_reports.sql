USE banking_transaction_benchmark;

-- 1. Top 10 accounts by number of successful transactions.
-- A transfer counts once for each participating account.
WITH account_activity AS (
    SELECT source_account_id AS account_id
    FROM bank_transaction
    WHERE status = 'SUCCESS' AND source_account_id IS NOT NULL

    UNION ALL

    SELECT destination_account_id AS account_id
    FROM bank_transaction
    WHERE status = 'SUCCESS' AND destination_account_id IS NOT NULL
)
SELECT account_id, COUNT(*) AS successful_transactions
FROM account_activity
GROUP BY account_id
ORDER BY successful_transactions DESC, account_id
LIMIT 10;

-- 2. Count rejections and technical attempts by outcome and reason.
-- UNKNOWN means the commit was unconfirmed at the time of the attempt.
-- A later confirmed outcome does not erase that event.
SELECT 'REJECTED' AS status,
       outcome_reason AS reason,
       COUNT(*) AS occurrence_count
FROM bank_transaction
WHERE status = 'REJECTED'
GROUP BY outcome_reason

UNION ALL

SELECT CASE WHEN failure_stage = 'COMMIT' THEN 'UNKNOWN' ELSE 'FAILED' END AS status,
       failure_reason AS reason,
       COUNT(*) AS occurrence_count
FROM failed_transaction
GROUP BY CASE WHEN failure_stage = 'COMMIT' THEN 'UNKNOWN' ELSE 'FAILED' END,
         failure_reason

ORDER BY status, occurrence_count DESC, reason;

-- 3. Daily amount moved successfully, grouped by transaction type.
SELECT DATE(completed_at) AS transaction_day,
       transaction_type,
       COUNT(*) AS transaction_count,
       SUM(amount) AS total_amount
FROM bank_transaction
WHERE status = 'SUCCESS'
GROUP BY DATE(completed_at), transaction_type
ORDER BY transaction_day, transaction_type;

-- 4. Accounts involved in more than N successful transactions.
SET @min_transactions = 500;

WITH account_activity AS (
    SELECT source_account_id AS account_id
    FROM bank_transaction
    WHERE status = 'SUCCESS' AND source_account_id IS NOT NULL

    UNION ALL

    SELECT destination_account_id AS account_id
    FROM bank_transaction
    WHERE status = 'SUCCESS' AND destination_account_id IS NOT NULL
)
SELECT account_id, COUNT(*) AS successful_transactions
FROM account_activity
GROUP BY account_id
HAVING COUNT(*) > @min_transactions
ORDER BY successful_transactions DESC, account_id;

-- 5. Customer history, including technical attempts (requires migration 09).
-- Each transaction outcome appears once, even for transfers within the customer.
-- A separate failure_id identifies each attempt. Do not sum attempt amounts.
-- Ownership is determined from current accounts. Legacy failures without
-- either account ID cannot be attributed and are included only in report 2.
SET @customer_id = 1;

WITH customer_accounts AS (
    SELECT account_id
    FROM account
    WHERE customer_id = @customer_id
)
SELECT t.transaction_id, t.created_at AS event_at, t.completed_at,
       t.transaction_type, t.source_account_id, t.destination_account_id,
       t.amount, t.status, t.outcome_reason AS reason,
       'TRANSACTION' AS event_kind, NULL AS failure_id,
       NULL AS failure_stage, NULL AS duration_ms
FROM bank_transaction AS t
WHERE EXISTS (
    SELECT 1 FROM customer_accounts AS a
    WHERE a.account_id IN (t.source_account_id, t.destination_account_id)
)

UNION ALL

SELECT f.transaction_id, f.recorded_at, NULL,
       f.transaction_type, f.source_account_id, f.destination_account_id,
       f.amount,
       CASE WHEN f.failure_stage = 'COMMIT' THEN 'UNKNOWN' ELSE 'FAILED' END,
       f.failure_reason, 'ATTEMPT', f.failure_id, f.failure_stage, f.duration_ms
FROM failed_transaction AS f
WHERE EXISTS (
    SELECT 1 FROM customer_accounts AS a
    WHERE a.account_id IN (f.source_account_id, f.destination_account_id)
)
ORDER BY event_at, transaction_id, event_kind, failure_id;