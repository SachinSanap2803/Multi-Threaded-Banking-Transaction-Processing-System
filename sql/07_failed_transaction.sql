CREATE TABLE IF NOT EXISTS banking_transaction_system.failed_transaction (
    failure_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    transaction_id VARCHAR(64) NOT NULL,
    transaction_type ENUM('DEPOSIT', 'WITHDRAWAL', 'TRANSFER') NOT NULL,
    failure_stage ENUM('CONNECT', 'PROCESS', 'COMMIT') NOT NULL,
    error_category VARCHAR(64) NOT NULL,
    failure_reason VARCHAR(255) NOT NULL,
    sql_state CHAR(5),
    vendor_error_code INT,
    recorded_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    INDEX idx_failure_transaction (transaction_id, recorded_at)
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS banking_transaction_benchmark.failed_transaction
    LIKE banking_transaction_system.failed_transaction;

SHOW CREATE TABLE banking_transaction_system.failed_transaction;
SHOW CREATE TABLE banking_transaction_benchmark.failed_transaction;