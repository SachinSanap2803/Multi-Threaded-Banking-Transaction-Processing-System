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

-- 2. Business rejections and technical failures grouped by reason.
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

-- 5. Complete history for one customer, including rejected requests.
-- EXISTS keeps a transfer between two of the customer's accounts on one row.
SET @customer_id = 1;

SELECT t.transaction_id, t.created_at, t.completed_at, t.transaction_type,
       t.source_account_id, t.destination_account_id,
       t.amount, t.status, t.outcome_reason
FROM bank_transaction AS t
WHERE EXISTS (
    SELECT 1
    FROM account AS a
    WHERE a.customer_id = @customer_id
      AND a.account_id IN (t.source_account_id, t.destination_account_id)
)
ORDER BY t.created_at, t.transaction_id;