-- ============================================================
-- BANKING TRANSACTION SYSTEM
-- Enhanced Failure Audit Information
-- ============================================================

-- Run once after 07_failed_transaction.sql.
-- Existing failure records are preserved.


-- ============================================================
-- 1. Update demonstration database
-- ============================================================

ALTER TABLE banking_transaction_system.failed_transaction

    ADD COLUMN source_account_id INT NULL
        AFTER transaction_type,

    ADD COLUMN destination_account_id INT NULL
        AFTER source_account_id,

    ADD COLUMN amount DECIMAL(15, 2) NULL
        AFTER destination_account_id,

    ADD COLUMN duration_ms BIGINT NULL
        AFTER amount,

    ADD CONSTRAINT chk_failure_duration
        CHECK (duration_ms IS NULL OR duration_ms >= 0);


-- ============================================================
-- 2. Update benchmark database
-- ============================================================

ALTER TABLE banking_transaction_benchmark.failed_transaction

    ADD COLUMN source_account_id INT NULL
        AFTER transaction_type,

    ADD COLUMN destination_account_id INT NULL
        AFTER source_account_id,

    ADD COLUMN amount DECIMAL(15, 2) NULL
        AFTER destination_account_id,

    ADD COLUMN duration_ms BIGINT NULL
        AFTER amount,

    ADD CONSTRAINT chk_benchmark_failure_duration
        CHECK (duration_ms IS NULL OR duration_ms >= 0);


-- ============================================================
-- 3. Verify demonstration database
-- ============================================================

DESCRIBE banking_transaction_system.failed_transaction;


-- ============================================================
-- 4. Verify benchmark database
-- ============================================================

DESCRIBE banking_transaction_benchmark.failed_transaction;


-- ============================================================
-- 5. Verify existing failure records
-- ============================================================

SELECT
    'DEMO' AS database_type,
    COUNT(*) AS failure_records
FROM banking_transaction_system.failed_transaction

UNION ALL

SELECT
    'BENCHMARK' AS database_type,
    COUNT(*) AS failure_records
FROM banking_transaction_benchmark.failed_transaction;