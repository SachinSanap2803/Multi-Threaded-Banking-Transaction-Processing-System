# Banking Transaction System Architecture

## 1. System Overview

NexaBank is a multi-threaded banking transaction processing system
developed using Java, Spring Boot, React and MySQL.

The system supports deposits, withdrawals, fund transfers, account
balance retrieval and transaction history.

It uses a layered architecture for the web application and a shared
transaction processing engine for banking operations and performance
benchmarking.

## 2. Technology Stack

| Component | Technology |
|---|---|
| Frontend | React 19, Vite, JavaScript, CSS |
| Backend | Java 22, Spring Boot |
| REST APIs | Spring Web MVC |
| Database | MySQL, InnoDB |
| Database Access | JDBC, PreparedStatement |
| Concurrency | ExecutorService, Future |
| Benchmark Connection Pool | HikariCP |
| Logging | SLF4J, Logback |
| Testing | JUnit 5, Mockito, MockMvc |
| Build Tool | Maven |
| Version Control | Git, GitHub |

## 3. High-Level Architecture

```mermaid
flowchart TD

    User["Banking Customer"]

    subgraph Frontend["Presentation Layer - React"]
        Dashboard["Account Dashboard"]
        Form["Transaction Form"]
        History["Transaction History"]
    end

    subgraph Backend["Spring Boot Backend"]

        subgraph Controllers["Controller Layer"]
            AC["AccountController"]
            TC["TransactionController"]
        end

        subgraph Services["Service Layer"]
            AS["AccountService"]
            TS["TransactionSubmissionService"]
            HS["TransactionHistoryService"]
        end

        subgraph Processing["Transaction Processing Engine"]
            TP["TransactionProcessor"]
            TD1["TransactionDispatcher"]
            DS["DepositService"]
            WS["WithdrawalService"]
            TRS["TransferService"]
        end

        subgraph Persistence["Data Access and Failure Recording"]
            AR["AccountRepository"]
            HR["TransactionHistoryRepository"]
            TR["TransactionRepository"]
            FR["FailureRecorder"]
        end
    end

    DB[("MySQL - InnoDB")]

    User --> Dashboard
    User --> Form
    User --> History

    Dashboard -->|GET /api/accounts| AC
    Form -->|POST /api/transactions| TC
    History -->|GET /api/transactions| TC

    AC --> AS
    TC --> TS
    TC --> HS

    AS --> AR
    HS --> HR

    TS --> TP
    TP -->|Account ownership check| AS
    TP --> TD1

    TD1 --> DS
    TD1 --> WS
    TD1 --> TRS

    DS --> TR
    WS --> TR
    TRS --> TR

    DS -.-> FR
    WS -.-> FR
    TRS -.-> FR

    DS -->|Account JDBC| DB
    WS -->|Account JDBC| DB
    TRS -->|Account JDBC| DB

    AR --> DB
    HR --> DB
    TR --> DB
    FR --> DB

    classDef frontend fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef controller fill:#ede9fe,stroke:#7c3aed,color:#3b0764
    classDef service fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef engine fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef repository fill:#cffafe,stroke:#0891b2,color:#164e63
    classDef database fill:#fee2e2,stroke:#dc2626,color:#7f1d1d

    class Dashboard,Form,History frontend
    class AC,TC controller
    class AS,TS,HS service
    class TP,TD1,DS,WS,TRS engine
    class AR,HR,TR,FR repository
    class DB database
```

## 4. Application Entry Points

The system provides three main execution paths.

| Entry Point | Responsibility |
|---|---|
| BankingWebApplication | Starts the Spring Boot REST application |
| Main | Executes a console-based transfer |
| BenchmarkRunner | Executes generated concurrent transactions |

The web application and benchmark runner use the transaction
processing engine. The console application also provides direct
access to transfer functionality.

## 5. Architectural Layers

### 5.1 Presentation Layer

The React frontend provides an interactive banking dashboard.

Responsibilities include:

- Displaying customer accounts and balances.
- Displaying total account balance.
- Submitting deposits, withdrawals and transfers.
- Validating transaction inputs.
- Displaying transaction results.
- Retrieving recent transaction history.
- Refreshing account balances after transactions.

The frontend communicates with the backend through REST APIs
using JSON.

### 5.2 Controller Layer

Controllers receive HTTP requests and return HTTP responses.

| Controller | Responsibility |
|---|---|
| AccountController | Retrieves customer accounts |
| TransactionController | Handles transaction submission and history |

The controller layer translates transaction outcomes into
appropriate HTTP responses.

### 5.3 Service Layer

The service layer coordinates banking operations and business
validation.

| Service | Responsibility |
|---|---|
| AccountService | Retrieves customer-owned accounts |
| TransactionSubmissionService | Coordinates submission and account ownership checks |
| TransactionHistoryService | Retrieves recent transactions |
| DepositService | Validates and credits an account |
| WithdrawalService | Validates and debits an account |
| TransferService | Performs an atomic transfer between accounts |

The banking operation services also manage JDBC transaction
boundaries and account locking.

### 5.4 Repository Layer

The repository layer handles database access using JDBC and
parameterized SQL statements.

| Repository | Responsibility |
|---|---|
| AccountRepository | Retrieves customer account information |
| TransactionHistoryRepository | Retrieves transaction history |
| TransactionRepository | Registers transaction IDs and records outcomes |

Account locking and balance updates are performed directly
by the banking operation services using the same JDBC connection
as transaction registration.

### 5.5 Database Layer

MySQL with the InnoDB storage engine provides transactional
persistence and row-level locking.

| Table | Purpose |
|---|---|
| customer | Stores customer information |
| account | Stores account balances and account status |
| bank_transaction | Stores transaction requests and outcomes |
| failed_transaction | Stores technical failure information |

## 6. REST API Endpoints

| HTTP Method | Endpoint | Purpose |
|---|---|---|
| GET | /api/accounts | Retrieve customer accounts |
| POST | /api/transactions | Submit a banking transaction |
| GET | /api/transactions | Retrieve recent transaction history |

The current application uses a demonstration customer with
customer ID 1. Customer authentication is outside the current
implementation.

## 7. Transaction Processing Flow

```mermaid
sequenceDiagram
    actor User
    participant UI as React Frontend
    participant API as REST Controller
    participant Service as Submission Service
    participant Pool as TransactionProcessor
    participant Engine as Banking Engine
    participant DB as MySQL

    User->>UI: Enter transaction details
    UI->>UI: Validate input and generate transaction ID
    UI->>API: POST /api/transactions
    API->>Service: Submit transaction
    Service->>Pool: Submit task
    Pool->>DB: Check customer account ownership

    alt Account selection valid
        Pool->>Engine: Dispatch transaction
        Engine->>DB: Begin transaction and register ID

        alt Duplicate transaction ID
            Engine->>DB: Roll back attempt
            Engine-->>Pool: Duplicate request
        else New transaction
            Engine->>DB: Lock required account rows
            Engine->>Engine: Validate business rules

            alt Valid transaction
                Engine->>DB: Update balances
                Engine->>DB: Record SUCCESS and commit
                Engine-->>Pool: SUCCESS
            else Business rejection
                Engine->>DB: Record REJECTED and commit
                Engine-->>Pool: REJECTED
            end
        end
    else Invalid account selection
        Pool-->>Service: Validation error
    end

    Pool-->>Service: Complete Future
    Service-->>API: Return outcome or error
    API-->>UI: HTTP response
    UI-->>User: Display transaction result
```

Technical database failures follow a separate rollback and
failure-recording path.

## 8. Multi-Threaded Processing Architecture

The transaction processing engine uses a bounded worker pool
to process multiple transactions concurrently.

```mermaid
flowchart TD

    Web["Web Transaction Requests"]
    Generator["WorkloadGenerator"]
    Runner["BenchmarkRunner"]

    Web --> WebPool["Web TransactionProcessor"]
    Generator --> Runner
    Runner --> BenchmarkPool["Benchmark TransactionProcessor"]

    WebPool --> Dispatcher["TransactionDispatcher"]
    BenchmarkPool --> Dispatcher

    Dispatcher --> Deposit["DepositService"]
    Dispatcher --> Withdrawal["WithdrawalService"]
    Dispatcher --> Transfer["TransferService"]

    Deposit --> JDBC["JDBC Connections"]
    Withdrawal --> JDBC
    Transfer --> JDBC

    JDBC --> Demo[("Demo Database")]
    JDBC --> Benchmark[("Benchmark Database")]

    classDef pool fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef service fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef database fill:#fef3c7,stroke:#d97706,color:#78350f

    class WebPool,BenchmarkPool pool
    class Deposit,Withdrawal,Transfer service
    class Demo,Benchmark database
```

The web application and benchmark runner execute separately
and select their respective databases through configuration.

### Concurrency Components

| Component | Purpose |
|---|---|
| TransactionProcessor | Manages worker threads and bounded task submission |
| TransactionDispatcher | Selects the appropriate banking operation |
| Future | Retrieves the asynchronous task outcome |
| ExecutorService | Executes concurrent tasks |
| HikariCP | Reuses benchmark database connections |

A bounded queue limits pending work. When the web transaction
queue is full, the application can return a BUSY response.

## 9. Transaction Consistency

Each banking operation executes within a database transaction.

The system uses:

- Explicit JDBC transaction management.
- Disabled auto-commit during transaction processing.
- Row-level locking using SELECT ... FOR UPDATE.
- Deterministic account locking order for transfers.
- Commit and rollback operations.
- Unique transaction IDs for duplicate prevention.
- BigDecimal for monetary calculations.
- DECIMAL(15,2) for monetary storage.

A successful transfer commits both balance changes and the
transaction outcome together.

A business rejection records its reason without modifying
account balances.

## 10. Database Connection Management

The application uses separate databases for demonstration
and performance benchmarking.

| Database | Purpose |
|---|---|
| banking_transaction_system | Web application and demonstration |
| banking_transaction_benchmark | Isolated performance testing |

Normal application connections use JDBC DriverManager.

Benchmark connections use a shared HikariCP connection pool.

| Benchmark Pool Setting | Value |
|---|---|
| Pool name | BankingBenchmarkPool |
| Maximum pool size | 20 |
| Minimum idle connections | 1 |
| Maximum outstanding benchmark requests | 100 |

Database credentials are loaded from environment configuration.
The local .env file is excluded from version control.

## 11. Logging and Failure Management

The system uses SLF4J and Logback for structured logging.

Logged information includes:

- Transaction ID
- Operation type
- Masked account identifiers
- Transaction outcome
- Execution duration
- Error category
- SQL state and vendor error code when applicable

FailureRecorder handles technical database failures using
the following stages.

| Stage | Description |
|---|---|
| CONNECT | Database connection failure |
| PROCESS | Transaction processing failure |
| COMMIT | Transaction commit could not be confirmed |

A separate database connection is used to persist failure
information independently of the original transaction.

An uncertain commit outcome requires verification using the
original transaction ID before retrying.

## 12. Performance Summary

The benchmark executes 50,000 generated requests per
worker configuration against 100 accounts.

| Workers | Requests per second | Execution time |
|---:|---:|---:|
| 1 | 322.74 | 154.921 s |
| 5 | 1,106.84 | 45.173 s |
| 10 | 1,606.22 | 31.129 s |
| 20 | 1,875.03 | 26.666 s |

The 20-worker configuration achieved a 5.81x speedup over
the single-worker configuration, with zero technical failures
across all four measured runs.

## 13. Related Documentation

- [ER Diagram](er-diagram.md)
- [Transaction Design Notes](design-notes.md)
- [SQL Query Analysis](sql-analysis.md)
- [Performance Analysis](performance-analysis.md)
- [Frontend Verification](frontend-verification.md)
- [Sample Transaction Logs](sample-transactions.log)