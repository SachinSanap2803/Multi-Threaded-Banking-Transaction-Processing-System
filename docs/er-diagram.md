# Banking Transaction System — ER Diagram

```mermaid
erDiagram
    CUSTOMER ||--o{ ACCOUNT : owns

    CUSTOMER {
        INT customer_id PK
        VARCHAR full_name
    }

    ACCOUNT {
        INT account_id PK
        INT customer_id FK
        DECIMAL balance
        ENUM status
    }

    BANK_TRANSACTION {
        VARCHAR transaction_id PK
        ENUM transaction_type
        INT source_account_id
        INT destination_account_id
        DECIMAL amount
        ENUM status
        VARCHAR outcome_reason
        TIMESTAMP created_at
        TIMESTAMP completed_at
    }

    FAILED_TRANSACTION {
        BIGINT failure_id PK
        VARCHAR transaction_id
        ENUM transaction_type
        ENUM failure_stage
        VARCHAR error_category
        VARCHAR failure_reason
        CHAR sql_state
        INT vendor_error_code
        TIMESTAMP recorded_at
    }
```

## How the tables relate

- **Customer and account.** One customer can own multiple accounts. Each account
  belongs to one customer through the `account.customer_id` foreign key.
- **Accounts and transaction history.** `source_account_id` and
  `destination_account_id` store the account IDs submitted with a request.
  A deposit uses the destination, a withdrawal uses the source, and a transfer
  uses both. Keeping these as request values lets the system record a rejection
  even when a submitted account ID does not exist.
- **Transactions and failed attempts.** `transaction_id` identifies a request.
  Its primary key in `bank_transaction` prevents duplicate balance changes.
  In `failed_transaction`, each technical failure gets its own `failure_id`.
  The transaction ID links attempts logically and can appear more than once.
  An attempt can also have a failure record when rollback removed its pending
  transaction row.