# Transaction Design Notes

## 1. Design Objectives

NexaBank is designed to process concurrent banking transactions
while maintaining financial consistency, transaction traceability
and reliable failure handling.

The primary design objectives are:

- Prevent negative account balances.
- Prevent duplicate financial transactions.
- Maintain atomicity during fund transfers.
- Prevent lost updates under concurrent execution.
- Preserve transaction outcomes and technical failure information.
- Support high-volume transaction processing.
- Provide structured logging and measurable performance.

## 2. Transaction Boundaries

Each deposit, withdrawal and transfer executes within an
independent MySQL transaction using JDBC.

The banking service explicitly disables auto-commit.

```java
connection.setAutoCommit(false);
```

The transaction processing lifecycle consists of:

1. Validate the transaction request.
2. Register the unique transaction ID.
3. Acquire the required account locks.
4. Validate account status and business rules.
5. Update account balances when permitted.
6. Record the transaction outcome.
7. Commit the database transaction.

A successful transfer commits the debit, credit and transaction
history within the same database transaction.

A business rejection commits the rejection reason without
modifying account balances.

When a database operation fails before commit, the service
attempts to roll back all changes.

### Transaction Processing Flow

```mermaid
flowchart TD
    A["Receive Transaction Request"] --> B["Validate Request"]
    B --> C["Begin Database Transaction"]
    C --> D["Register Transaction ID"]
    D --> E{"Duplicate ID?"}

    E -- Yes --> F["Rollback Attempt"]
    F --> G["Return Duplicate Response"]

    E -- No --> H["Lock Required Accounts"]
    H --> I{"Business Rules Satisfied?"}

    I -- Yes --> J["Update Account Balances"]
    J --> K["Record SUCCESS"]

    I -- No --> L["Record REJECTED"]

    K --> M["Commit Transaction"]
    L --> M

    M --> N["Return Confirmed Outcome"]

    H -. SQL Error .-> O["Attempt Rollback"]
    J -. SQL Error .-> O
    K -. SQL Error .-> O
    L -. SQL Error .-> O

    O --> P["Record Technical Failure"]
    M -. Commit Error .-> Q["Record Unconfirmed Outcome"]

    classDef success fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef failure fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef decision fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef process fill:#dbeafe,stroke:#2563eb,color:#172554

    class K,N success
    class F,G,L,O,P,Q failure
    class E,I decision
    class A,B,C,D,H,J,M process
```

### ACID Properties

| Property | Implementation |
|---|---|
| Atomicity | Balance modifications and transaction outcomes commit together |
| Consistency | Business validation and database constraints maintain valid balances |
| Isolation | InnoDB transactions and row-level locking coordinate concurrent operations |
| Durability | MySQL InnoDB provides persistence for committed transactions |

## 3. Concurrency Control

### 3.1 Pessimistic Locking

The application uses pessimistic row-level locking through
SELECT ... FOR UPDATE.

```sql
SELECT balance, status
FROM account
WHERE account_id = ?
FOR UPDATE;
```

The transaction acquires an exclusive lock on the selected
account row before checking and updating its balance.

Other transactions requesting conflicting locks must wait
until the current transaction commits or rolls back.

This approach ensures that workers make balance decisions
using the latest available locked account state.

### 3.2 Mandatory Concurrent Withdrawal Scenario

Consider an account with an opening balance of ₹10,000.

Two workers simultaneously request withdrawals of ₹7,000
and ₹5,000.

| Step | Worker 1 | Worker 2 | Committed Balance |
|---|---|---|---:|
| 1 | Acquires account lock | Waiting | ₹10,000 |
| 2 | Debits ₹7,000 | Waiting | ₹10,000 |
| 3 | Commits and releases lock | Acquires lock | ₹3,000 |
| 4 | Completed | Checks balance | ₹3,000 |
| 5 | Completed | Rejects ₹5,000 withdrawal | ₹3,000 |

If Worker 2 acquires the lock first, the final balance
is ₹5,000 and Worker 1 is rejected.

Both execution orders preserve the following invariants:

- Exactly one withdrawal succeeds.
- Exactly one withdrawal is rejected.
- The account balance remains non-negative.
- Both transaction outcomes are recorded.

WithdrawalServiceTest verifies this scenario using repeated
concurrent executions.

### 3.3 Problems Prevented

| Problem | Prevention Mechanism |
|---|---|
| Lost updates | Exclusive row-level locks |
| Negative balances | Locked balance validation and CHECK constraint |
| Dirty balance decisions | Transaction isolation and locking reads |
| Partial transfers | Atomic transaction boundaries |
| Duplicate processing | Unique transaction IDs |
| Unbounded task accumulation | Bounded worker queue |

## 4. Deadlock Risk Reduction

A transfer requires locks on both participating accounts.

Consider two simultaneous transfers.

- Transaction A transfers money from account 1001 to 1002.
- Transaction B transfers money from account 1002 to 1001.

If each worker locks its source account first, both workers
could wait indefinitely until the database detects the deadlock.

The application acquires account locks in ascending account-ID order.

```java
int firstId = Math.min(fromId, toId);
int secondId = Math.max(fromId, toId);
```

Both transactions therefore request account 1001 before
account 1002.

```mermaid
flowchart TD
    A["Transfer A: 1001 to 1002"] --> C["Request Lock on 1001"]
    B["Transfer B: 1002 to 1001"] --> C
    C --> D["Acquire Lock on 1002"]
    D --> E["Validate Balances"]
    E --> F["Debit and Credit"]
    F --> G["Commit and Release Locks"]

    classDef request fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef locking fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef success fill:#dcfce7,stroke:#16a34a,color:#14532d

    class A,B request
    class C,D,E locking
    class F,G success
```

Each worker follows the same locking sequence independently.
A competing worker waits when the first lock is unavailable.

Deterministic locking reduces circular waiting and deadlock risk.

Other database interactions may still produce deadlocks or
lock wait timeouts. These are handled through exception handling,
rollback and failure recording.

ConcurrentTransferTest verifies opposite-direction transfers
and preservation of the combined account balance.

## 5. Idempotency and Duplicate Prevention

Every transaction contains a unique transaction ID.

The database enforces uniqueness through the primary key on
bank_transaction.transaction_id.

```sql
transaction_id VARCHAR(64) PRIMARY KEY
```

The application registers the transaction ID before performing
any financial modification.

### Duplicate Request Handling

1. The client generates a transaction ID.
2. The application attempts to register the transaction.
3. A new transaction ID allows processing to continue.
4. An existing transaction ID stops duplicate processing.
5. The REST API returns HTTP 409 for duplicate requests.

The database uniqueness constraint also protects against
concurrent submissions containing identical transaction IDs.

### Example

| Request | Transaction ID | Amount | Result |
|---|---|---:|---|
| Initial request | TXN-001 | ₹3,000 | SUCCESS |
| Repeated request | TXN-001 | ₹3,000 | DUPLICATE |

Only one debit and one credit are committed.

If the original transaction rolls back completely, its
registration also rolls back, allowing another attempt with
the original transaction ID.

Automated tests verify duplicate prevention for deposits,
withdrawals and transfers.

## 6. Monetary Precision and Validation

The application uses Java BigDecimal and MySQL DECIMAL(15,2)
for monetary calculations and storage.

```java
BigDecimal amount = new BigDecimal("500.00");
```

```sql
balance DECIMAL(15,2)
```

The maximum supported positive monetary value is
9,999,999,999,999.99.

### Business Validation Rules

- Transaction amounts must be greater than zero.
- Monetary values must contain at most two decimal places.
- Accounts must exist.
- Accounts must be active.
- Withdrawals must have sufficient available balance.
- Transfers must use different source and destination accounts.
- Deposit and transfer credits must remain within the
  supported balance limit.
- Transaction IDs must contain 1 to 64 characters.

The database also enforces a non-negative account balance.

```sql
CHECK (balance >= 0)
```

## 7. Custom Exception Handling

The application uses dedicated exception classes to represent
specific transaction errors.

| Exception | Responsibility |
|---|---|
| InvalidTransactionException | Invalid transaction input or business rule |
| DuplicateTransactionException | Previously registered transaction ID |
| AccountNotFoundException | Requested account does not exist |
| InsufficientBalanceException | Available balance cannot cover the requested amount |
| SQLException | Technical database failure |

Business exceptions are handled according to the processing
stage so that eligible rejected requests retain their audit history.

Unexpected database failures follow the technical failure
handling path.

## 8. Failure Handling and Auditability

The application distinguishes business rejections from
technical failures.

### 8.1 Business Rejections

Examples include:

- Insufficient account balance.
- Inactive account.
- Transfer between identical accounts.
- Maximum destination balance exceeded.

Registered business rejections are stored in bank_transaction
with the REJECTED status and an appropriate outcome reason.

No account balance modification is committed for a rejected
transaction.

### 8.2 Technical Failures

Technical database failures are handled by FailureRecorder.

| Failure Stage | Reported Outcome | Description |
|---|---|---|
| CONNECT | FAILED | Unable to establish a database connection |
| PROCESS | FAILED | Database processing encountered an error |
| COMMIT | UNKNOWN | Final commit outcome could not be confirmed |

FailureRecorder attempts to persist technical failure details
through a separate JDBC connection with auto-commit enabled.

This allows the failure record to survive rollback of the
original transaction.

```mermaid
flowchart TD
    A["Database Processing Error"] --> B["Attempt Rollback"]
    B --> C["Preserve Original Exception"]
    C --> D["FailureRecorder"]
    D --> E["Write Structured ERROR Log"]
    E --> F["Open Independent JDBC Connection"]
    F --> G{"Failure Record Saved?"}

    G -- Yes --> H["Persist Failure Audit Record"]
    G -- No --> I["Log Recording Error"]

    H --> J["Propagate Original Exception"]
    I --> J

    classDef failure fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef process fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef success fill:#dcfce7,stroke:#16a34a,color:#14532d

    class A,B,I failure
    class C,D,E,F,G,J process
    class H success
```

If failure recording also fails, the application preserves
the original exception and attaches the recording error
as a suppressed exception when appropriate.

### 8.3 Enhanced Failure Audit Information

The failure audit migration adds the following fields to
failed_transaction.

| Field | Purpose |
|---|---|
| source_account_id | Identifies the submitted source account |
| destination_account_id | Identifies the submitted destination account |
| amount | Preserves the requested monetary amount |
| duration_ms | Records elapsed processing time in milliseconds |

Additional diagnostic information includes:

- Original transaction ID.
- Transaction type.
- Failure stage.
- Error category.
- Failure reason.
- SQL state.
- Vendor error code.
- Failure recording timestamp.

These fields support technical investigation and customer
transaction history reporting.

### 8.4 Uncertain Commit Outcomes

A connection failure during commit may leave the final
transaction outcome uncertain.

The application preserves the original transaction ID
for investigation.

A commit-stage failure is classified as UNKNOWN in failure
reports because the database may have completed the commit.

The stored transaction outcome should be verified before retrying.

### 8.5 Post-Commit Connection Cleanup

A connection cleanup failure may occur after MySQL has already
confirmed a transaction outcome.

The banking services preserve the confirmed SUCCESS or REJECTED
outcome and record the connection cleanup error separately.

This prevents a confirmed transaction from being incorrectly
reported as a failed financial operation.

PostCommitCleanupTest verifies this behavior for deposits,
withdrawals and transfers.

### 8.6 Account Ownership Lookup Failures

The web submission service verifies that selected accounts
belong to the demonstration customer before dispatching a request.

Database errors during this lookup generate structured error
logs using the ACCOUNT_LOOKUP stage.

These logs include the transaction ID, masked account identifiers,
operation, duration and database error details.

The original exception is propagated to the controller.

Unverified account ownership information is excluded from
customer transaction history.

## 9. REST API Error Handling and Retry Strategy

The REST API returns consistent application statuses to the frontend.

| HTTP Status | Application Status | Description |
|---|---|---|
| 200 | SUCCESS | Transaction completed |
| 400 | INVALID | Invalid transaction request |
| 409 | DUPLICATE | Transaction ID already exists |
| 422 | REJECTED | Business rule violation |
| 500 | FAILED | Transaction processing failure |
| 503 | BUSY | Transaction queue is full |
| 503 | UNCONFIRMED | Transaction outcome could not be confirmed |

### Frontend Retry Behaviour

The React frontend generates transaction IDs using
`crypto.randomUUID()`.

The application preserves the original request and transaction ID
when receiving BUSY or UNCONFIRMED outcomes.

The frontend also handles:

- Invalid requests without a transaction ID.
- Unexpected API response formats.
- Mismatched transaction identifiers.
- Network communication failures.
- Duplicate submission prevention during processing.

Confirmed validation errors allow users to correct the submitted
information.

Unconfirmed requests retain their original transaction IDs
during the current form session.

## 10. Multi-Threaded Processing Design

The transaction engine uses a bounded thread pool to execute
multiple banking operations concurrently.

| Component | Design Purpose |
|---|---|
| ThreadPoolExecutor | Controls concurrent worker execution |
| ArrayBlockingQueue | Limits pending transaction requests |
| Callable | Represents executable transaction tasks |
| Future | Retrieves processing outcomes |
| TransactionDispatcher | Selects the appropriate banking service |
| AbortPolicy | Rejects submissions when capacity is exhausted |

A bounded queue prevents unlimited accumulation of pending work.

When the web processing queue cannot accept another transaction,
the API returns HTTP 503 with a BUSY status.

Each banking operation uses an independent JDBC transaction.

## 11. Database Connection Management

The demonstration application obtains JDBC connections through
DriverManager.

The benchmark uses HikariCP to reduce repeated connection
creation overhead.

| Configuration | Value |
|---|---:|
| Maximum pool size | 20 |
| Minimum idle connections | 1 |
| Maximum outstanding benchmark requests | 100 |
| Benchmark accounts | 100 |
| Opening balance per account | ₹10,000 |
| Workload seed | 42 |

Benchmark workers borrow database connections when required
and return them to the shared connection pool after processing.

The application uses separate databases for demonstration
and performance testing to isolate their data.

## 12. Database Indexing Strategy

### 12.1 Transaction ID Primary Key

```sql
PRIMARY KEY (transaction_id)
```

Purpose:

- Enforce transaction ID uniqueness.
- Prevent duplicate financial processing.
- Support efficient transaction lookup.

### 12.2 Transaction Status and Outcome Reason

```sql
(status, outcome_reason)
```

Purpose:

- Filter transactions by status.
- Group rejected transactions by reason.
- Support rejection-frequency reporting.
- Enable covering index access for suitable queries.

### 12.3 Recent Account Transactions

```sql
(source_account_id, created_at DESC, transaction_id DESC)
```

Purpose:

- Retrieve outgoing account transactions.
- Support chronological ordering.
- Provide deterministic ordering for identical timestamps.
- Reduce additional sorting for matching queries.

### 12.4 Failure Transaction Lookup

```sql
(transaction_id, recorded_at)
```

Purpose:

- Locate technical failures associated with a transaction.
- Investigate repeated processing attempts.
- Support chronological failure investigation.

### 12.5 Index Trade-offs

Additional indexes improve selected read operations but increase
storage requirements and maintenance overhead during inserts
and updates.

Reporting indexes are selected according to query requirements
and evaluated using MySQL EXPLAIN execution plans.

## 13. Logging and Observability

The application uses SLF4J and Logback for structured logging.

### Logging Levels

| Level | Usage |
|---|---|
| DEBUG | Diagnostic information and failure persistence confirmation |
| INFO | Successful banking operations |
| WARN | Business rejections |
| ERROR | Technical failures and connection cleanup errors |

Transaction logs contain relevant diagnostic fields including:

- Timestamp.
- Thread name.
- Transaction ID.
- Operation type.
- Masked account identifiers.
- Transaction result.
- Execution duration.
- Error category.
- SQL state and vendor error code when applicable.

### Log Management

| Configuration | Value |
|---|---|
| Active log file | logs/banking-system.log |
| Archive directory | logs/archive/ |
| Maximum individual log file size | 10 MB |
| Maximum history | 30 days |
| Total archive size limit | 500 MB |
| Default application logging level | INFO |

Account identifiers are masked in application transaction logs.

Database credentials are stored in local environment configuration
and excluded from version control.

The logging level can be configured using the
`BANKING_LOG_LEVEL` property.

## 14. Benchmark Design and Integrity Verification

The performance benchmark uses a deterministic workload containing
deposits, withdrawals and transfers.

BenchmarkSetup verifies the following conditions before execution.

- Correct benchmark database.
- Exactly 100 benchmark accounts in the configured account range.
- Active account status.
- Opening balance of ₹10,000 per account.
- Empty transaction history.
- Empty technical failure history.

The same workload seed is used across different worker
configurations.

### Recorded Performance Results

| Workers | Requests | Successful | Rejected | Failed | TPS |
|---:|---:|---:|---:|---:|---:|
| 1 | 50,000 | 49,198 | 802 | 0 | 322.74 |
| 5 | 50,000 | 49,197 | 803 | 0 | 1,106.84 |
| 10 | 50,000 | 49,196 | 804 | 0 | 1,606.22 |
| 20 | 50,000 | 49,196 | 804 | 0 | 1,875.03 |

The fastest measured configuration achieved a 5.81x speedup
over the single-worker configuration.

Throughput includes successfully processed requests and
business rejections.

### Post-Benchmark Integrity Checks

The integrity verification script checks:

- Transaction status distribution.
- Negative account balances.
- Duplicate transaction identifiers.
- Technical failure records.
- Business rejection reasons.
- Combined balance reconciliation.
- Individual account balance reconciliation.

The expected combined balance is calculated using:

```text
Expected Balance =
Opening Balance
+ Successful Deposits
- Successful Withdrawals
```

Transfers between benchmark accounts preserve the combined
account balance.

## 15. Automated Testing Strategy

The project contains 68 automated test executions across
11 test classes.

| Test Class | Coverage |
|---|---|
| DepositServiceTest | Deposits, validation, rollback and failure audit |
| WithdrawalServiceTest | Withdrawal validation and concurrent withdrawals |
| TransferServiceTest | Transfers, duplicate prevention and rollback |
| ConcurrentTransferTest | Opposite-direction concurrent transfers |
| TransactionDispatcherTest | Dispatch, transfer rollback and failure audit |
| TransactionProcessorTest | Worker queue capacity |
| PostCommitCleanupTest | Confirmed transaction outcome preservation |
| WorkloadGeneratorTest | Repeatable workload generation |
| AccountControllerTest | Account REST endpoints |
| TransactionControllerTest | Transaction REST endpoints |
| TransactionSubmissionServiceTest | Account ownership and request submission |

Failure audit tests verify account identifiers, transaction
amounts, recorded durations, failure stages and database
error codes.

### Latest Verified Results

| Metric | Result |
|---|---:|
| Total tests | 68 |
| Passed | 68 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |

## 16. Design Limitations and Future Improvements

The current implementation focuses on concurrent transaction
processing, financial consistency and database performance.

Potential improvements include:

- Customer authentication and role-based authorization.
- Connection pooling for the web application.
- Persistent recovery of unconfirmed client requests.
- Server-side pagination for transaction history.
- Database lock-wait monitoring.
- Connection acquisition time measurement.
- Controlled retries for confirmed transient failures.
- Additional benchmark repetitions and statistical analysis.

## 17. Related Documentation

- [Project README](../README.md)
- [System Architecture](architecture.md)
- [ER Diagram](er-diagram.md)
- [SQL Query Analysis](sql-analysis.md)
- [Performance Analysis](performance-analysis.md)
- [Frontend Verification](frontend-verification.md)
- [Sample Structured Logs](sample-transactions.log)
- [Failure Audit Migration](../sql/09_enhance_failure_audit.sql)
- [Database Integrity Verification](../sql/08_integrity_verification.sql)