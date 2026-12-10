# Banking Transaction System Architecture

The application has two entry points. `Main` accepts a transfer from the console.
`BenchmarkRunner` submits generated deposits, withdrawals, and transfers to a
bounded worker pool. Both paths use the same dispatcher and banking services.

```mermaid
flowchart TD
    Main["Main · console transfer"] --> Dispatcher
    Generator["WorkloadGenerator"] --> Runner["BenchmarkRunner"]
    Runner --> Pool["TransactionProcessor · bounded worker pool"]
    Pool --> Dispatcher["TransactionDispatcher"]

    Dispatcher --> Deposit["DepositService"]
    Dispatcher --> Withdrawal["WithdrawalService"]
    Dispatcher --> Transfer["TransferService"]

    Deposit --> DB["MySQL · InnoDB"]
    Withdrawal --> DB
    Transfer --> DB

    Deposit -.-> Failure["FailureRecorder"]
    Withdrawal -.-> Failure
    Transfer -.-> Failure
    Failure --> DB
```

## How a request is processed

1. The dispatcher selects a service using the request type and preserves the
   transaction ID when calling it.
2. The service uses `TransactionRepository` to register the ID. The primary key
   on `bank_transaction` prevents a repeated ID from moving money twice.
3. The service locks the relevant account rows and checks the business rules.
   Transfers lock both accounts in ascending account-ID order.
4. For a successful request, the balance changes and the `SUCCESS` history row
   commit together. A business rejection records `REJECTED` and its reason.
5. On a SQL failure, the service tracks the stage and attempts rollback when
   appropriate. `FailureRecorder` logs the error and uses a separate connection
   to save the failure record. A commit error requires checking the stored outcome.

## Database connections

`DatabaseConnection` obtains JDBC connections for both entry points. The demo
uses `banking_transaction_system`. Benchmark workers borrow connections from a
shared HikariCP pool connected to `banking_transaction_benchmark`.