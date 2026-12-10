CREATE DATABASE IF NOT EXISTS banking_transaction_system;
USE banking_transaction_system;

CREATE TABLE IF NOT EXISTS customer (
    customer_id INT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS account (
    account_id INT PRIMARY KEY,
    customer_id INT NOT NULL,
    balance DECIMAL(15, 2) NOT NULL,
    status ENUM('ACTIVE', 'INACTIVE') NOT NULL DEFAULT 'ACTIVE',

    CONSTRAINT fk_account_customer
        FOREIGN KEY (customer_id) REFERENCES customer(customer_id),
    CONSTRAINT chk_account_balance
        CHECK (balance >= 0)
) ENGINE = InnoDB;

START TRANSACTION;

INSERT INTO customer (customer_id, full_name)
SELECT 1, 'Demo Customer'
WHERE NOT EXISTS (
    SELECT 1 FROM customer WHERE customer_id = 1
);

INSERT INTO account (account_id, customer_id, balance, status)
SELECT seed.account_id, 1, seed.opening_balance, 'ACTIVE'
FROM (
    SELECT 1001 AS account_id, 10000.00 AS opening_balance
    UNION ALL
    SELECT 1002, 2000.00
) AS seed
WHERE NOT EXISTS (
    SELECT 1 FROM account AS existing
    WHERE existing.account_id = seed.account_id
);

COMMIT;

SELECT c.full_name, a.account_id, a.balance, a.status
FROM customer AS c
JOIN account AS a ON a.customer_id = c.customer_id
WHERE a.account_id IN (1001, 1002)
ORDER BY a.account_id;