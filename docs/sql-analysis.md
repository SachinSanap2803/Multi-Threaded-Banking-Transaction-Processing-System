# SQL Query Analysis and Index Optimization

## 1. Overview

NexaBank uses MySQL with the InnoDB storage engine to maintain account
balances, transaction history and technical failure records.

The reporting queries analyze transaction activity, business rejections,
technical failures and customer history.

The benchmark database contains 100 accounts and 50,000 transaction
records from the final benchmark execution.

## 2. SQL reports

The reporting queries are available in
[04_reports.sql](../sql/04_reports.sql).

| Report | Purpose |
|---|---|
| Top 10 active accounts | Identify accounts participating in the most successful transactions |
| Rejections and technical failures | Count business rejections and technical attempts by outcome and reason |
| Daily transaction summary | Calculate successful transaction counts and amounts by date and operation |
| High-activity accounts | Identify accounts exceeding a configurable transaction threshold |
| Customer transaction history | Retrieve transaction outcomes and technical attempts associated with customer accounts |

### Account activity

Deposits contribute to the destination account's activity.
Withdrawals contribute to the source account's activity.
Transfers contribute once to each participating account.

The activity reports use `UNION ALL` to retain every participating
account before grouping the results.

The high-activity report uses a configurable threshold of 500
successful transactions.

## 3. Benchmark dataset

The final benchmark execution used 20 worker threads and a shared
HikariCP connection pool.

| Metric | Result |
|---|---:|
| Benchmark accounts | 100 |
| Total requests | 50,000 |
| Successful transactions | 49,196 |
| Business rejections | 804 |
| Technical failures | 0 |
| Success rate | 98.392% |
| Rejection rate | 1.608% |
| Execution time | 26.666 seconds |
| Throughput | 1,875.03 requests/second |

All 804 business rejections were caused by insufficient balance.

See [Performance Analysis](performance-analysis.md) for the complete
worker configuration comparison.

## 4. Query optimization

MySQL `EXPLAIN` was used to examine query execution plans before and
after adding reporting indexes.

The following observations were recorded during the original
50,000-transaction indexing experiment.

| Query | Before indexing | After indexing |
|---|---|---|
| Transaction lookup by ID | Primary key lookup, 1 estimated row | Primary key lookup, 1 estimated row |
| Original status and reason grouping | Full table scan, 48,532 estimated rows | Index range scan, 804 estimated rows |
| Latest 20 outgoing transactions for account 2045 | Full table scan, 48,532 estimated rows and a separate sort | Indexed lookup, 354 estimated matches and no separate sort |

The row counts represent MySQL optimizer estimates.
Query execution times were not measured during this comparison.

## 5. Indexing strategy

### 5.1 Transaction ID primary key

```sql
PRIMARY KEY (transaction_id)
```

The primary key supports direct transaction lookups and enforces
transaction ID uniqueness.

The application registers a transaction ID before modifying account
balances to prevent duplicate requests from moving money twice.

### 5.2 Transaction status and reason index

```sql
CREATE INDEX idx_transaction_status_reason
    ON bank_transaction (status, outcome_reason);
```

This composite index supports filtering transactions by status and
grouping matching records by outcome reason.

It allows MySQL to retrieve the columns required for the business
rejection report directly from the index.

### 5.3 Recent outgoing transaction index

```sql
CREATE INDEX idx_transaction_source_recent
    ON bank_transaction (
        source_account_id,
        created_at DESC,
        transaction_id DESC
    );
```

This index supports retrieving recent outgoing transactions for
a particular account.

The account ID supports filtering, while the remaining columns
support descending chronological ordering.

The transaction ID provides a consistent ordering when multiple
transactions have the same creation timestamp.

Both reporting indexes are defined in
[06_reporting_indexes.sql](../sql/06_reporting_indexes.sql).

Additional indexes require storage and maintenance during data
modifications. Their usefulness depends on the workload and query
patterns.

## 6. Rejection and failure analysis

The updated reporting query combines information from
`bank_transaction` and `failed_transaction` using `UNION ALL`.

| Classification | Source | Meaning |
|---|---|---|
| `REJECTED` | `bank_transaction` | A business rule prevented the transaction |
| `FAILED` | `failed_transaction` | A technical error occurred during connection or processing |
| `UNKNOWN` | `failed_transaction` | A commit error left the outcome unconfirmed |

The technical attempt classification uses the following expression.

```sql
CASE
    WHEN failure_stage = 'COMMIT' THEN 'UNKNOWN'
    ELSE 'FAILED'
END
```

A commit error can occur after MySQL has persisted the transaction.
The stored transaction outcome must be checked before deciding
whether to retry.

A subsequent confirmed outcome does not remove the original
technical attempt from the audit history.

### Verified combined report execution plan

The updated execution plan was verified on 15 December 2026
against the benchmark database containing 50,000 transactions.

| Query stage | Access type | Index | Estimated rows |
|---|---|---|---:|
| Business rejections | ref | idx_transaction_status_reason | 804 |
| Technical attempts | ALL | None | 1 |
| Combined result | ALL | None | — |

The business rejection query uses a covering index, allowing
MySQL to retrieve the required columns directly from the index.

The estimated 804 matching rows correspond to the 804 actual
business rejections recorded during the final benchmark run.

The technical attempt query performs a full scan of
`failed_transaction` and uses a temporary result for grouping.
The optimizer estimated one row, while the actual table
contained zero failure records.

The combined result uses `UNION ALL` followed by a temporary
result and filesort to satisfy the final ordering requirements.

The updated query distinguishes between confirmed processing
failures and unconfirmed commit outcomes using the `FAILED`
and `UNKNOWN` classifications.

The execution plans were verified using
[05_explain_queries.sql](../sql/05_explain_queries.sql).

## 7. Customer transaction history

The customer history report uses a common table expression to
identify accounts belonging to a selected customer.

An `EXISTS` condition checks whether either participating account
belongs to the customer.

This prevents a transfer between two accounts owned by the same
customer from appearing twice in the transaction results.

The report combines two event categories.

| Event kind | Description |
|---|---|
| `TRANSACTION` | A transaction history record from `bank_transaction` |
| `ATTEMPT` | A technical failure record from `failed_transaction` |

Each technical attempt has its own `failure_id`.
Multiple attempts can share the same transaction ID.

The enhanced failure audit includes additional request information.

| Column | Purpose |
|---|---|
| `source_account_id` | Identifies the source account when applicable |
| `destination_account_id` | Identifies the destination account when applicable |
| `amount` | Stores the requested transaction amount |
| `duration_ms` | Stores the elapsed processing time in milliseconds |

Technical attempt amounts must be excluded from calculations of
successfully moved money.

Historical failure records without either account ID cannot be
associated with a customer through this report.

See [09_enhance_failure_audit.sql](../sql/09_enhance_failure_audit.sql)
for the failure audit schema enhancement.

## 8. Execution plan screenshots

The following screenshots document the original indexing experiment.

### Transaction lookup using the primary key

![Primary key transaction lookup](img.png)

MySQL selected the `PRIMARY` index with `const` access and estimated
one matching row.

### Status and outcome reason grouping

![Composite index for status and outcome reason](img_1.png)

MySQL selected `idx_transaction_status_reason` with range access
and estimated 804 matching index entries.

This screenshot represents the original single-table grouping query.

### Recent outgoing transactions

![Composite index for recent outgoing transactions](img_2.png)

MySQL selected `idx_transaction_source_recent` with `ref` access
and estimated 354 matching rows.

The composite index supported the requested ordering without
requiring a separate sort.

## 9. Database integrity verification

The project includes a separate SQL verification script to check
the consistency of benchmark data after concurrent processing.

Run the verification against the populated benchmark database
before resetting the workload.

See [08_integrity_verification.sql](../sql/08_integrity_verification.sql).

## 10. Related documentation

- [System architecture](architecture.md)
- [Entity relationship diagram](er-diagram.md)
- [Transaction design notes](design-notes.md)
- [Performance analysis](performance-analysis.md)
- [SQL reports](../sql/04_reports.sql)
- [Execution plan queries](../sql/05_explain_queries.sql)
- [Reporting indexes](../sql/06_reporting_indexes.sql)
- [Failure audit schema](../sql/07_failed_transaction.sql)
- [Database integrity verification](../sql/08_integrity_verification.sql)
- [Enhanced failure auditing](../sql/09_enhance_failure_audit.sql)