-- ============================================================
-- BANKING TRANSACTION SYSTEM
-- Post-Benchmark Database Integrity Verification
--
-- Workload: 50,000 simulated transactions
-- Benchmark accounts: 2001 to 2100
-- Opening balance per account: 10000.00
-- Combined opening balance: 1000000.00
--
-- Execute after the benchmark and before resetting the database.
-- All queries are read-only.
-- ============================================================

USE banking_transaction_benchmark;


-- ============================================================
-- 1. Transaction status summary
-- Expected: Successful and rejected counts match runner output.
-- ============================================================

SELECT
    status,
    COUNT(*) AS transaction_count
FROM bank_transaction
GROUP BY status;


-- ============================================================
-- 2. Negative balance verification
-- Expected: 0
-- ============================================================

SELECT
    COUNT(*) AS negative_balance_accounts
FROM account
WHERE balance < 0;


-- ============================================================
-- 3. Duplicate transaction verification
-- Expected: 50000 unique transactions and 0 duplicates
-- ============================================================

SELECT
    COUNT(*) AS total_transactions,
    COUNT(DISTINCT transaction_id) AS unique_transactions,
    COUNT(*) - COUNT(DISTINCT transaction_id)
        AS duplicate_transactions
FROM bank_transaction;


-- ============================================================
-- 4. Database failure verification
-- Expected: 0
-- ============================================================

SELECT
    COUNT(*) AS failed_transactions
FROM failed_transaction;


-- ============================================================
-- 5. Business rejection analysis
-- Expected: Rejection count matches benchmark output.
-- ============================================================

SELECT
    status,
    outcome_reason,
    COUNT(*) AS occurrence_count
FROM bank_transaction
WHERE status = 'REJECTED'
GROUP BY status, outcome_reason
ORDER BY occurrence_count DESC;


-- ============================================================
-- 6. Combined balance reconciliation
-- Expected: balance_difference = 0.00
-- ============================================================

WITH transaction_totals AS (
    SELECT
        COALESCE(SUM(
            CASE
                WHEN transaction_type = 'DEPOSIT'
                THEN amount
                ELSE 0
            END
        ), 0) AS total_deposits,

        COALESCE(SUM(
            CASE
                WHEN transaction_type = 'WITHDRAWAL'
                THEN amount
                ELSE 0
            END
        ), 0) AS total_withdrawals

    FROM bank_transaction
    WHERE status = 'SUCCESS'
),
account_totals AS (
    SELECT SUM(balance) AS actual_balance
    FROM account
    WHERE account_id BETWEEN 2001 AND 2100
)
SELECT
    1000000.00 AS opening_balance,
    total_deposits,
    total_withdrawals,

    1000000.00 + total_deposits
        - total_withdrawals AS expected_balance,

    actual_balance,

    actual_balance -
        (1000000.00 + total_deposits
        - total_withdrawals) AS balance_difference

FROM transaction_totals
CROSS JOIN account_totals;


-- ============================================================
-- 7. Individual account balance reconciliation
-- Expected: 100 matching accounts and 0 mismatches
-- ============================================================

WITH account_movements AS (
    SELECT
        destination_account_id AS account_id,
        amount AS balance_change
    FROM bank_transaction
    WHERE status = 'SUCCESS'
      AND transaction_type IN ('DEPOSIT', 'TRANSFER')

    UNION ALL

    SELECT
        source_account_id AS account_id,
        -amount AS balance_change
    FROM bank_transaction
    WHERE status = 'SUCCESS'
      AND transaction_type IN ('WITHDRAWAL', 'TRANSFER')
),
reconciliation AS (
    SELECT
        a.account_id,
        a.balance AS actual_balance,

        10000.00 + COALESCE(
            SUM(m.balance_change), 0
        ) AS expected_balance

    FROM account a

    LEFT JOIN account_movements m
        ON a.account_id = m.account_id

    WHERE a.account_id BETWEEN 2001 AND 2100

    GROUP BY a.account_id, a.balance
)
SELECT
    COUNT(*) AS accounts_checked,

    SUM(actual_balance = expected_balance)
        AS matching_accounts,

    SUM(actual_balance <> expected_balance)
        AS mismatched_accounts

FROM reconciliation;