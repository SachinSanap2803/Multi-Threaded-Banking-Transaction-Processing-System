CREATE DATABASE IF NOT EXISTS banking_transaction_benchmark;
USE banking_transaction_benchmark;

CREATE TABLE IF NOT EXISTS customer (
    customer_id INT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS account (
    account_id INT PRIMARY KEY,
    customer_id INT NOT NULL,
    balance DECIMAL(15, 2) NOT NULL,
    status ENUM('ACTIVE', 'INACTIVE') NOT NULL DEFAULT 'ACTIVE',

    CONSTRAINT fk_benchmark_account_customer
        FOREIGN KEY (customer_id) REFERENCES customer(customer_id),
    CONSTRAINT chk_benchmark_balance
        CHECK (balance >= 0)
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS bank_transaction
    LIKE banking_transaction_system.bank_transaction;

-- Create one benchmark customer and 100 accounts on the first run.
START TRANSACTION;

INSERT INTO customer (customer_id, full_name)
SELECT 1, 'Benchmark Customer'
WHERE NOT EXISTS (
    SELECT 1 FROM customer WHERE customer_id = 1
);

INSERT INTO account (account_id, customer_id, balance, status)
WITH RECURSIVE account_numbers (n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM account_numbers WHERE n < 100
)
SELECT 2000 + n, 1, 10000.00, 'ACTIVE'
FROM account_numbers
WHERE NOT EXISTS (
    SELECT 1 FROM account WHERE account_id = 2000 + n
);

COMMIT;

-- Verify the starting state.
SELECT
    DATABASE() AS database_name,
    COUNT(*) AS account_count,
    MIN(balance) AS lowest_balance,
    MAX(balance) AS highest_balance,
    SUM(balance) AS total_balance
FROM account
WHERE account_id BETWEEN 2001 AND 2100;

SELECT COUNT(*) AS transaction_count
FROM bank_transaction;