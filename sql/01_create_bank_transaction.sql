USE banking_transaction_system;

CREATE TABLE IF NOT EXISTS bank_transaction (
    transaction_id VARCHAR(64) PRIMARY KEY,

    transaction_type ENUM('DEPOSIT', 'WITHDRAWAL', 'TRANSFER') NOT NULL,
    source_account_id INT,
    destination_account_id INT,
    amount DECIMAL(15, 2) NOT NULL,

    status ENUM('PENDING', 'SUCCESS', 'REJECTED', 'FAILED')
        NOT NULL DEFAULT 'PENDING',
    outcome_reason VARCHAR(255),

    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at TIMESTAMP(6) NULL
) ENGINE = InnoDB;

SHOW CREATE TABLE bank_transaction;