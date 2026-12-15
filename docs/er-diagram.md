# Banking Transaction System — ER Diagram

## 1. Database Overview

NexaBank uses MySQL with the InnoDB storage engine to maintain
customer information, account balances, transaction history and
technical failure records.

The application uses two separate databases.

| Database | Purpose |
|---|---|
| banking_transaction_system | Web application and demonstration |
| banking_transaction_benchmark | Performance testing and SQL analysis |

Both databases share the following logical table structure after
applying the failure audit migration.

## 2. Entity Relationship Diagram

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
        INT source_account_id
        INT destination_account_id
        DECIMAL amount
        BIGINT duration_ms
        ENUM failure_stage
        VARCHAR error_category
        VARCHAR failure_reason
        CHAR sql_state
        INT vendor_error_code
        TIMESTAMP recorded_at
    }
```

The diagram displays relationships enforced through database foreign
keys. Transaction and failure records also use logical relationships
through account identifiers and transaction IDs.

## 3. Table Descriptions

### 3.1 CUSTOMER

Stores customer information.

| Column | Data Type | Description |
|---|---|---|
| customer_id | INT | Unique customer identifier and primary key |
| full_name | VARCHAR(100) | Customer's full name |

### 3.2 ACCOUNT

Stores customer account information and available balances.

| Column | Data Type | Description |
|---|---|---|
| account_id | INT | Unique account identifier and primary key |
| customer_id | INT | Foreign key referencing CUSTOMER |
| balance | DECIMAL(15,2) | Current account balance |
| status | ENUM | ACTIVE or INACTIVE |

### 3.3 BANK_TRANSACTION

Stores registered banking requests and their processing outcomes.

| Column | Data Type | Description |
|---|---|---|
| transaction_id | VARCHAR(64) | Unique transaction identifier and primary key |
| transaction_type | ENUM | DEPOSIT, WITHDRAWAL or TRANSFER |
| source_account_id | INT | Source account identifier |
| destination_account_id | INT | Destination account identifier |
| amount | DECIMAL(15,2) | Requested transaction amount |
| status | ENUM | PENDING, SUCCESS, REJECTED or FAILED |
| outcome_reason | VARCHAR(255) | Transaction outcome description |
| created_at | TIMESTAMP(6) | Request registration timestamp |
| completed_at | TIMESTAMP(6) | Transaction completion timestamp |

### 3.4 FAILED_TRANSACTION

Stores technical failure information independently of the original
banking transaction.

| Column | Data Type | Description |
|---|---|---|
| failure_id | BIGINT UNSIGNED | Auto-incrementing primary key |
| transaction_id | VARCHAR(64) | Original transaction identifier |
| transaction_type | ENUM | DEPOSIT, WITHDRAWAL or TRANSFER |
| source_account_id | INT | Requested source account |
| destination_account_id | INT | Requested destination account |
| amount | DECIMAL(15,2) | Requested transaction amount |
| duration_ms | BIGINT | Execution duration in milliseconds |
| failure_stage | ENUM | CONNECT, PROCESS or COMMIT |
| error_category | VARCHAR(64) | Technical exception category |
| failure_reason | VARCHAR(255) | Failure description |
| sql_state | CHAR(5) | SQL state code |
| vendor_error_code | INT | Database-specific error code |
| recorded_at | TIMESTAMP(6) | Failure recording timestamp |

## 4. Entity Relationships

### 4.1 Customer and Account

One customer can own multiple accounts.

Each account belongs to exactly one customer through the
`account.customer_id` foreign key.

**Relationship:** One-to-Many (1:N)

### 4.2 Account and Bank Transaction

An account can participate in multiple banking transactions as
a source or destination account.

| Operation | Source Account | Destination Account |
|---|---|---|
| DEPOSIT | NULL | Required |
| WITHDRAWAL | Required | NULL |
| TRANSFER | Required | Required |

Account identifiers are stored as submitted request values.

This allows the transaction engine to retain rejection records
even when a submitted account identifier does not exist.

Consequently, these account references are logical relationships
without database foreign key constraints.

### 4.3 Bank Transaction and Failed Transaction

The transaction ID logically associates banking requests with
technical failure attempts.

Each technical failure receives a unique failure ID.

Multiple failed attempts may share the same transaction ID.

A technical failure can exist independently when the original
transaction registration has been rolled back.

A foreign key constraint between these tables would prevent
recording certain rolled-back transaction attempts.

### 4.4 Account and Failed Transaction

The failure audit table stores source and destination account
identifiers whenever available.

These identifiers support:

- Customer transaction history reporting.
- Technical failure investigation.
- Transaction troubleshooting.
- Identification of affected accounts.

The account identifiers remain nullable to support different
transaction types, historical records and unavailable account
information.

## 5. Database Constraints

| Constraint | Purpose |
|---|---|
| PRIMARY KEY on customer_id | Uniquely identifies customers |
| PRIMARY KEY on account_id | Uniquely identifies accounts |
| PRIMARY KEY on transaction_id | Prevents duplicate transaction registration |
| PRIMARY KEY on failure_id | Uniquely identifies failure attempts |
| FOREIGN KEY on account.customer_id | Maintains customer-account integrity |
| CHECK balance >= 0 | Prevents negative account balances |
| CHECK duration_ms >= 0 | Prevents negative recorded execution durations |
| NOT NULL | Ensures mandatory fields contain values |
| ENUM | Restricts supported status and operation values |

The duration constraint permits NULL values for records where
execution duration is unavailable.

## 6. Transaction Audit Strategy

The system maintains an audit trail through two complementary tables.

| Table | Responsibility |
|---|---|
| bank_transaction | Registered requests and business outcomes |
| failed_transaction | Technical failure attempts and diagnostic information |

### Successful Transactions

Account balance modifications and transaction outcomes are committed
within the same database transaction.

### Rejected Transactions

Business rejections are recorded with the REJECTED status and an
appropriate outcome reason without changing account balances.

Examples include:

- Insufficient balance.
- Inactive account.
- Invalid transfer between identical accounts.
- Maximum account balance exceeded.

### Technical Failures

Technical database failures are recorded independently through
FailureRecorder using a separate JDBC connection.

This allows failure information to survive rollback of the original
transaction when the failure-recording connection is available.

| Failure Stage | Reported Status | Description |
|---|---|---|
| CONNECT | FAILED | Database connection could not be established |
| PROCESS | FAILED | Database processing encountered an error |
| COMMIT | UNKNOWN | Final commit outcome requires verification |

The FAILED and UNKNOWN classifications in failure reports are
derived from the failure stage.

An uncertain commit must be investigated using the original
transaction ID before retrying.

## 7. Database Indexes

The following indexes support transaction processing and reporting.

| Index | Indexed Columns | Purpose |
|---|---|---|
| PRIMARY | transaction_id | Duplicate prevention and transaction lookup |
| idx_transaction_status_reason | status, outcome_reason | Rejection analysis |
| idx_transaction_source_recent | source_account_id, created_at DESC, transaction_id DESC | Recent outgoing transaction retrieval |
| idx_failure_transaction | transaction_id, recorded_at | Technical failure lookup |

The additional reporting indexes are created in the benchmark
database through the reporting index script.

## 8. Enhanced Failure Audit Migration

The failure audit schema was enhanced through
[09_enhance_failure_audit.sql](../sql/09_enhance_failure_audit.sql).

The migration introduces four additional columns.

- `source_account_id`
- `destination_account_id`
- `amount`
- `duration_ms`

These fields improve transaction traceability and support
investigation of technical failures.

Existing failure records are preserved during migration.

The updated customer history report includes attributable technical
failure attempts alongside registered transaction outcomes.

An individual failure attempt is identified using its `failure_id`.
Financial reconciliation considers only successfully completed
transactions to prevent double counting.

## 9. Related SQL Scripts

| Script | Purpose |
|---|---|
| [00_create_demo_database.sql](../sql/00_create_demo_database.sql) | Demo database and account creation |
| [01_create_bank_transaction.sql](../sql/01_create_bank_transaction.sql) | Transaction history schema |
| [02_setup_benchmark.sql](../sql/02_setup_benchmark.sql) | Benchmark database setup |
| [03_reset_benchmark.sql](../sql/03_reset_benchmark.sql) | Benchmark state reset |
| [04_reports.sql](../sql/04_reports.sql) | Transaction reporting |
| [05_explain_queries.sql](../sql/05_explain_queries.sql) | Query execution plan analysis |
| [06_reporting_indexes.sql](../sql/06_reporting_indexes.sql) | Reporting index creation |
| [07_failed_transaction.sql](../sql/07_failed_transaction.sql) | Technical failure schema |
| [08_integrity_verification.sql](../sql/08_integrity_verification.sql) | Database integrity verification |
| [09_enhance_failure_audit.sql](../sql/09_enhance_failure_audit.sql) | Enhanced failure audit schema |

## 10. Related Documentation

- [System Architecture](architecture.md)
- [Transaction Design Notes](design-notes.md)
- [SQL Query Analysis](sql-analysis.md)
- [Performance Analysis](performance-analysis.md)
- [Frontend Verification](frontend-verification.md)
- [Sample Transaction Logs](sample-transactions.log)
- [Project README](../README.md)