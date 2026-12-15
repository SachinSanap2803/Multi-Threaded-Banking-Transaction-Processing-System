# Transaction Design Notes

## 1. Transaction Boundaries

Each deposit, withdrawal and transfer executes within an independent
MySQL transaction using JDBC.

The banking service disables auto-commit and performs the following
operations within the transaction.

1. Register the transaction ID.
2. Lock the required account rows.
3. Validate business rules.
4. Update account balances when permitted.
5. Record the transaction outcome.
6. Commit the transaction.

A successful transfer commits the debit, credit and transaction
history together.

A business rejection commits the rejection reason without changing
account balances.

When a database operation fails before commit, the service attempts
to roll back all changes.

### ACID Properties

| Property | Implementation |
|---|---|
| Atomicity | Balance changes and transaction history commit together |
| Consistency | Business validation prevents invalid balance changes |
| Isolation | InnoDB transactions and row-level locks coordinate concurrent updates |
| Durability | MySQL persists committed transactions through InnoDB |

## 2. Concurrency Control

### Pessimistic Locking

The application uses pessimistic row-level locking through
SELECT ... FOR UPDATE.

```sql
SELECT balance, status
FROM account
WHERE account_id = ?
FOR UPDATE;
```

The transaction acquires an exclusive lock on the selected account
row before validating and updating its balance.

Other transactions requesting a conflicting lock must wait until
the current transaction commits or rolls back.

This prevents concurrent workers from making balance decisions
using the same outdated account balance.

### Concurrent Withdrawal Example

Consider an account with an opening balance of ₹10,000.

Two workers simultaneously request withdrawals of ₹7,000
and ₹5,000.

| Step | Worker 1 | Worker 2 | Committed Balance |
|---|---|---|---:|
| 1 | Acquires account lock | Waiting | ₹10,000 |
| 2 | Withdraws ₹7,000 | Waiting | ₹10,000 |
| 3 | Commits and releases lock | Acquires lock | ₹3,000 |
| 4 | Completed | Checks available balance | ₹3,000 |
| 5 | Completed | Rejects withdrawal | ₹3,000 |

If Worker 2 acquires the lock first, the final balance is ₹5,000
and Worker 1 is rejected.

In either execution order, exactly one withdrawal succeeds.

The concurrency integration test verifies this behavior through
repeated execution.

### Problems Prevented

- Lost updates caused by concurrent balance modifications.
- Withdrawals exceeding the available balance.
- Balance decisions based on uncommitted changes from another worker.
- Partial transfers caused by processing failures before commit.

## 3. Deadlock Risk Reduction

Transfers require locks on two accounts.

Consider two concurrent transfers.

- Transaction A transfers money from account 1001 to 1002.
- Transaction B transfers money from account 1002 to 1001.

If each transaction locks its source account first, both transactions
could wait for each other.

The application acquires account locks in ascending account-ID order.

```java
int firstId = Math.min(fromId, toId);
int secondId = Math.max(fromId, toId);
```

Both transactions therefore attempt to lock account 1001 before
account 1002.

This deterministic locking order reduces circular waiting and
deadlock risk.

Other database operations can still cause deadlocks or lock
timeouts. Database exceptions are handled through rollback and
failure recording.

## 4. Idempotency and Duplicate Prevention

Every transaction contains a transaction ID.

The database enforces uniqueness through the primary key on
bank_transaction.transaction_id.

```sql
transaction_id VARCHAR(64) PRIMARY KEY
```

The application attempts to register the transaction before
performing any balance modification.

### Duplicate Request Handling

1. The client generates a transaction ID.
2. The application attempts to register the ID.
3. A new ID allows processing to continue.
4. An existing ID stops duplicate processing.
5. The REST API returns HTTP 409 for a duplicate transaction.

The database uniqueness constraint also protects against
concurrent submissions containing the same transaction ID.

### Example

| Request | Transaction ID | Amount | Result |
|---|---|---:|---|
| First request | TXN-001 | ₹3,000 | SUCCESS |
| Retry | TXN-001 | ₹3,000 | DUPLICATE |

Only one debit and one credit are committed.

Automated integration tests verify that repeated transaction IDs
cannot apply the same balance modification twice.

If an attempt rolls back completely, its transaction registration
also rolls back, allowing the original ID to be submitted again.

Clients must preserve the original transaction ID when retrying
an unconfirmed request.

## 5. Monetary Precision

The application uses Java BigDecimal and MySQL DECIMAL(15,2)
for monetary values.

```java
BigDecimal amount = new BigDecimal("500.00");
```

```sql
balance DECIMAL(15,2)
```

These data types provide decimal precision suitable for monetary
calculations.

The application validates monetary precision and supported numeric
limits before processing transactions.

Account balance calculations avoid binary floating-point arithmetic.

## 6. Business Rejections and Technical Failures

The application distinguishes business rejections from technical
processing failures.

| Scenario | Classification |
|---|---|
| Insufficient balance | Business rejection |
| Inactive account | Business rejection |
| Invalid transaction input | Validation error |
| Duplicate transaction ID | Duplicate request |
| Database connection failure | Technical failure |
| Lock wait timeout | Technical failure |
| Unconfirmed commit | Uncertain outcome |

Business rejections are recorded in bank_transaction with their
rejection reasons.

Technical database failures are handled by FailureRecorder.

### Failure Stages

| Stage | Description |
|---|---|
| CONNECT | Unable to establish a database connection |
| PROCESS | Database operation failed during processing |
| COMMIT | The database commit could not be confirmed |

FailureRecorder uses a separate JDBC connection to save technical
failure information in failed_transaction.

This allows failure records to survive rollback of the original
transaction.

If failure recording is also unsuccessful, the application emits
an ERROR log and preserves the recording exception as a suppressed
exception.

### Uncertain Commit Outcomes

A connection failure during commit can leave the final transaction
outcome uncertain.

The application preserves the transaction ID so that the stored
outcome can be checked before retrying.

A confirmed commit followed by a connection cleanup failure is
logged separately.

## 7. Multi-Threading Design

The transaction processing engine uses a fixed number of worker
threads and a bounded task queue.

| Component | Design Purpose |
|---|---|
| Worker pool | Controls the number of concurrent tasks |
| Bounded queue | Limits pending work |
| Future | Retrieves completed transaction outcomes |
| TransactionDispatcher | Routes requests by operation type |
| Independent JDBC transactions | Isolates database work between requests |

A bounded queue prevents unlimited accumulation of pending tasks.

When the web processing queue cannot accept a transaction,
the API returns HTTP 503 with a BUSY status.

## 8. Database Connection Management

The demonstration application obtains JDBC connections through
DriverManager.

The benchmark uses HikariCP connection pooling to reduce repeated
connection creation overhead.

| Configuration | Value |
|---|---:|
| Maximum pool size | 20 |
| Minimum idle connections | 1 |
| Maximum outstanding benchmark requests | 100 |

Each worker borrows a database connection when required and returns
it to the pool after processing.

Connection pooling reduces repeated socket creation and supports
the concurrent benchmark workload.

## 9. Reporting Indexes

The benchmark database uses additional indexes to support
frequently executed reporting queries.

### 9.1 Transaction ID Primary Key

```sql
PRIMARY KEY (transaction_id)
```

Purpose:

- Enforce unique transaction IDs.
- Support duplicate prevention.
- Enable efficient transaction lookup.

### 9.2 Transaction Status and Rejection Reason

```sql
(status, outcome_reason)
```

Purpose:

- Filter transactions by status.
- Group rejected transactions by rejection reason.
- Support rejection-frequency reports.

The composite index allows MySQL to retrieve the required status
and reason values from the index for suitable reporting queries.

### 9.3 Account Transaction History

```sql
(source_account_id, created_at DESC, transaction_id DESC)
```

Purpose:

- Locate outgoing transactions for a specific account.
- Retrieve the latest outgoing transactions efficiently.
- Provide deterministic ordering for identical timestamps.
- Reduce sorting work for matching queries.

### Index Trade-offs

Additional indexes improve selected read queries but increase
storage requirements and transaction write overhead.

Indexes are selected according to actual reporting requirements
and reviewed using MySQL EXPLAIN execution plans.

## 10. Logging and Observability

The application uses SLF4J and Logback for structured logging.

Transaction logs contain relevant diagnostic fields including:

- Transaction ID
- Operation type
- Masked account identifiers
- Result status
- Execution duration
- Failure category
- SQL state and vendor error code where applicable

Account identifiers are masked in transaction logs to reduce
unnecessary exposure of account information.

## 11. Design Limitations and Future Improvements

The current implementation focuses on transaction correctness,
concurrent processing and database performance.

Potential improvements include:

- Customer authentication and role-based authorization.
- Connection pooling for the web application.
- Persistent client-side recovery of unconfirmed requests.
- Monitoring of database lock waits and connection pool usage.
- Controlled retries for confirmed transient failures.
- Pagination for extended transaction history.

## 12. Related Documentation

- [System Architecture](architecture.md)
- [ER Diagram](er-diagram.md)
- [SQL Query Analysis](sql-analysis.md)
- [Performance Analysis](performance-analysis.md)
- [Frontend Verification](frontend-verification.md)
- [Sample Transaction Logs](sample-transactions.log)