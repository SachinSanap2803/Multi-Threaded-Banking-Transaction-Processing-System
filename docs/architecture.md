# NexaBank — Banking Transaction System Architecture

## 1. System Overview

NexaBank is a multi-threaded banking transaction processing
system developed using Java, Spring Boot, React and MySQL.

The application supports deposits, withdrawals, account-to-account
transfers, balance retrieval and transaction history.

The system follows a layered web architecture with a shared
transaction processing engine that supports concurrent execution,
transaction consistency, duplicate prevention and failure auditing.

## 2. Technology Stack

| Component | Technology |
|---|---|
| Programming Language | Java 22 |
| Backend Framework | Spring Boot 4.2.0 |
| Frontend Framework | React 19 |
| Frontend Build Tool | Vite 7 |
| Frontend Styling | CSS |
| Icons | Lucide React |
| REST APIs | Spring Web MVC |
| Database | MySQL 8 |
| Storage Engine | InnoDB |
| Database Access | JDBC, PreparedStatement |
| Connection Pooling | HikariCP 7.0.2 |
| Concurrency | ThreadPoolExecutor, Callable, Future |
| Task Queue | ArrayBlockingQueue |
| Logging | SLF4J, Logback |
| Environment Configuration | dotenv-java |
| Testing | JUnit 5, Mockito, MockMvc |
| Build Tool | Maven |
| Version Control | Git and GitHub |

## 3. High-Level System Architecture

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

        subgraph Services["Application Service Layer"]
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

        subgraph Persistence["Data Access Layer"]
            AR["AccountRepository"]
            HR["TransactionHistoryRepository"]
            TR["TransactionRepository"]
        end

        subgraph Observability["Logging and Failure Management"]
            FR["FailureRecorder"]
            Logger["SLF4J and Logback"]
        end

    end

    DB[("MySQL - InnoDB")]
    Logs["Console and Rolling Log Files"]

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
    TP -->|Ownership lookup| AS
    TP -->|Validated request| TD1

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

    FR -->|Independent connection| DB

    FR --> Logger
    TS -.-> Logger
    Processing -.-> Logger

    Logger --> Logs

    classDef frontend fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef controller fill:#ede9fe,stroke:#7c3aed,color:#3b0764
    classDef service fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef engine fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef repository fill:#cffafe,stroke:#0891b2,color:#164e63
    classDef database fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef logging fill:#fce7f3,stroke:#db2777,color:#831843

    class Dashboard,Form,History frontend
    class AC,TC controller
    class AS,TS,HS service
    class TP,TD1,DS,WS,TRS engine
    class AR,HR,TR repository
    class DB database
    class FR,Logger,Logs logging
```

## 4. Application Entry Points

The application provides three primary execution paths.

| Entry Point | Responsibility |
|---|---|
| BankingWebApplication | Starts the Spring Boot REST application |
| Main | Executes a console-based transfer demonstration |
| BenchmarkRunner | Executes generated concurrent banking transactions |

The console application, web application and benchmark runner
share the core banking transaction services.

BenchmarkSetup provides an additional utility for validating
the benchmark database before execution.

## 5. Architectural Layers

### 5.1 Presentation Layer

The React frontend provides an interactive banking dashboard
through reusable components.

| Component | Responsibility |
|---|---|
| main.jsx | Application state and account data coordination |
| Header.jsx | Dashboard header and refresh controls |
| Sidebar.jsx | Application navigation |
| AccountCards.jsx | Account balance and status presentation |
| TransactionForm.jsx | Transaction validation, confirmation and submission |
| TransactionHistory.jsx | Transaction history, searching, filtering and pagination |
| ToastNotification.jsx | Transaction feedback notifications |
| styles.css | Application styling and responsive layout |

The frontend communicates with the backend through REST APIs
using JSON.

During development, the Vite proxy forwards requests under
`/api` to the Spring Boot backend.

| Application | Default Address |
|---|---|
| React frontend | http://localhost:5173 |
| Spring Boot backend | http://localhost:8080 |

### 5.2 Controller Layer

Controllers receive HTTP requests, delegate operations to the
application services and return structured HTTP responses.

| Controller | Responsibility |
|---|---|
| AccountController | Retrieves customer account information |
| TransactionController | Processes transaction submissions and history requests |

The controller layer provides consistent HTTP status codes and
user-facing response messages.

### 5.3 Application Service Layer

Application services coordinate account retrieval, ownership
validation and transaction submission.

| Service | Responsibility |
|---|---|
| AccountService | Retrieves customer-owned accounts |
| TransactionSubmissionService | Coordinates worker submission and account ownership validation |
| TransactionHistoryService | Retrieves recent customer transactions |

Account ownership is checked before dispatching a web transaction
to the banking operation services.

The current implementation uses demonstration customer ID 1.

### 5.4 Transaction Processing Engine

The transaction processing engine performs banking operations
and coordinates concurrent execution.

| Component | Responsibility |
|---|---|
| TransactionRequest | Represents a banking transaction request |
| TransactionProcessor | Manages bounded concurrent task execution |
| TransactionDispatcher | Routes requests according to transaction type |
| DepositService | Validates and credits an account |
| WithdrawalService | Validates and debits an account |
| TransferService | Performs atomic account-to-account transfers |

The banking operation services manage JDBC transaction boundaries,
account locking, business validation and balance modifications.

### 5.5 Repository Layer

The repository layer uses JDBC and parameterized SQL statements
to communicate with MySQL.

| Repository | Responsibility |
|---|---|
| AccountRepository | Retrieves customer accounts |
| TransactionHistoryRepository | Retrieves recent transaction history |
| TransactionRepository | Registers transaction IDs and records outcomes |

Balance updates and locking queries are executed directly by
the banking operation services using the same JDBC transaction
as transaction registration and outcome recording.

### 5.6 Configuration Layer

| Component | Responsibility |
|---|---|
| TransactionProcessingConfig | Configures transaction processing components for Spring |
| DatabaseConnection | Creates JDBC connections and manages benchmark connection pooling |
| logback.xml | Configures structured console and rolling file logging |
| .env | Stores local database connection configuration |
| vite.config.js | Configures the frontend development proxy |

### 5.7 Exception Handling Layer

Custom exceptions represent specific transaction errors.

| Exception | Responsibility |
|---|---|
| InvalidTransactionException | Invalid transaction inputs or business rules |
| DuplicateTransactionException | Duplicate transaction identifiers |
| InsufficientBalanceException | Insufficient available balance |
| AccountNotFoundException | Missing account records |

Database exceptions are handled separately through rollback,
failure recording and appropriate API responses.

## 6. REST API Architecture

### Available Endpoints

| HTTP Method | Endpoint | Purpose |
|---|---|---|
| GET | /api/accounts | Retrieve customer accounts |
| POST | /api/transactions | Submit a banking transaction |
| GET | /api/transactions | Retrieve recent transaction history |

### Example Transfer Request

```json
{
    "transactionId": "TXN-10001",
    "type": "TRANSFER",
    "sourceAccountId": 1001,
    "destinationAccountId": 1002,
    "amount": "500.00"
}
```

### Example Successful Response

```json
{
    "transactionId": "TXN-10001",
    "status": "SUCCESS",
    "message": "Transaction completed."
}
```

### Transaction Response Statuses

| HTTP Status | Application Status | Meaning |
|---|---|---|
| 200 | SUCCESS | Transaction completed |
| 400 | INVALID | Invalid transaction request |
| 409 | DUPLICATE | Transaction ID already exists |
| 422 | REJECTED | Business rule violation |
| 500 | FAILED | Transaction processing failure |
| 503 | BUSY | Transaction processing queue is full |
| 503 | UNCONFIRMED | Transaction outcome could not be confirmed |

## 7. End-to-End Transaction Processing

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
    UI->>UI: Validate inputs
    UI-->>User: Display confirmation dialog

    User->>UI: Confirm transaction
    UI->>UI: Generate transaction ID
    UI->>API: POST /api/transactions

    API->>Service: Submit transaction
    Service->>Pool: Submit task

    Pool->>DB: Retrieve customer accounts
    DB-->>Pool: Return account information

    alt Valid account ownership
        Pool->>Engine: Dispatch transaction
        Engine->>DB: Begin transaction and register ID

        alt Duplicate transaction ID
            Engine->>DB: Roll back registration attempt
            Engine-->>Pool: Duplicate exception

        else New transaction
            Engine->>DB: Lock required account rows
            Engine->>Engine: Validate business rules

            alt Valid transaction
                Engine->>DB: Update account balances
                Engine->>DB: Record SUCCESS and commit
                Engine-->>Pool: SUCCESS

            else Business rejection
                Engine->>DB: Record REJECTED and commit
                Engine-->>Pool: REJECTED
            end
        end

    else Invalid account ownership
        Pool-->>Service: Validation exception
    end

    Service->>Service: Retrieve Future result
    Service-->>API: Return outcome or exception
    API-->>UI: HTTP response
    UI-->>User: Display transaction notification

    opt Refresh required
        UI->>API: Refresh accounts and history
        API-->>UI: Updated banking information
    end
```

Technical database failures follow the failure-handling
architecture described in Section 10.

## 8. Multi-Threaded Processing Architecture

The application uses Java concurrency utilities to process
multiple banking operations concurrently.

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

    Deposit --> Connection["DatabaseConnection"]
    Withdrawal --> Connection
    Transfer --> Connection

    Connection -->|Demo mode| Driver["DriverManager"]
    Connection -->|Benchmark mode| Hikari["HikariCP"]

    Driver --> DemoDB[("Demo Database")]
    Hikari --> BenchmarkDB[("Benchmark Database")]

    classDef input fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef pool fill:#ede9fe,stroke:#7c3aed,color:#3b0764
    classDef service fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef database fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef connection fill:#fef3c7,stroke:#d97706,color:#78350f

    class Web,Generator,Runner input
    class WebPool,BenchmarkPool,Dispatcher pool
    class Deposit,Withdrawal,Transfer service
    class Driver,Hikari,Connection connection
    class DemoDB,BenchmarkDB database
```

The web application and benchmark runner execute separately
and select their database connection mode through configuration.

### Concurrency Components

| Component | Purpose |
|---|---|
| ThreadPoolExecutor | Controls concurrent worker execution |
| ArrayBlockingQueue | Maintains bounded pending tasks |
| Callable | Represents transaction processing tasks |
| Future | Retrieves asynchronous processing results |
| AbortPolicy | Rejects tasks when worker and queue capacity are exhausted |
| HikariCP | Reuses benchmark database connections |

### Thread Safety Measures

- Independent JDBC transactions for banking operations.
- Row-level locking using SELECT FOR UPDATE.
- Deterministic account locking order.
- Database-enforced transaction ID uniqueness.
- Bounded task submission.
- Explicit commit and rollback operations.
- BigDecimal monetary calculations.

## 9. Database Architecture

MySQL with the InnoDB storage engine provides transactional
persistence and row-level locking.

### Database Separation

| Database | Purpose |
|---|---|
| banking_transaction_system | Web application, console demonstration and integration testing |
| banking_transaction_benchmark | Performance testing and reporting |

### Database Tables

| Table | Columns | Responsibility |
|---|---:|---|
| customer | 2 | Customer information |
| account | 4 | Account balances, ownership and status |
| bank_transaction | 9 | Transaction registration and business outcomes |
| failed_transaction | 13 | Technical failure attempts and diagnostic information |

### Transaction Consistency

Each banking operation executes within a database transaction.

Successful transfers commit the debit, credit and transaction
outcome together.

Business rejections preserve the rejection reason without
modifying account balances.

Duplicate requests are detected through transaction registration
and the transaction ID primary key.

Transfers acquire account locks in ascending account-ID order
to reduce deadlock risk.

### Connection Pool Configuration

The benchmark database uses HikariCP connection pooling.

| Configuration | Value |
|---|---|
| Pool name | BankingBenchmarkPool |
| Maximum pool size | 20 |
| Minimum idle connections | 1 |
| Maximum outstanding benchmark requests | 100 |

The demonstration application uses JDBC DriverManager.

## 10. Failure Handling and Audit Architecture

The system separates business rejections from technical failures.

```mermaid
flowchart TD

    Request["Transaction Request"]
    Ownership{"Ownership Lookup Successful?"}
    Process["Banking Transaction Processing"]
    Outcome{"Processing Outcome"}

    Request --> Ownership

    Ownership -- Yes --> Process
    Ownership -- Database Error --> LookupLog["ACCOUNT_LOOKUP Error Log"]

    Process --> Outcome

    Outcome -->|Success| Success["Update Balances"]
    Outcome -->|Business Rejection| Reject["Record Rejection Reason"]
    Outcome -->|SQL Error| Rollback["Attempt Rollback"]
    Outcome -->|Commit Error| Unknown["Unconfirmed Commit"]

    Success --> Commit["Commit Transaction"]
    Reject --> Commit

    Commit --> History[("bank_transaction")]

    Rollback --> Recorder["FailureRecorder"]
    Unknown --> Recorder

    Recorder --> Logger["Structured ERROR Logging"]
    Recorder --> Separate["Independent JDBC Connection"]

    Separate --> Failed[("failed_transaction")]
    Separate -. Recording Failure .-> Fallback["Additional ERROR Log"]

    classDef success fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef failure fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef process fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef database fill:#ede9fe,stroke:#7c3aed,color:#3b0764
    classDef warning fill:#fef3c7,stroke:#d97706,color:#78350f

    class Success,Commit success
    class Rollback,Recorder,Fallback,LookupLog failure
    class Request,Process,Separate,Logger process
    class History,Failed database
    class Ownership,Outcome,Reject,Unknown warning
```

### 10.1 Business Rejections

Registered business rejections are stored in bank_transaction
with their rejection reason.

Examples include:

- Insufficient balance.
- Inactive account.
- Invalid same-account transfer.
- Maximum balance limit exceeded.

### 10.2 Technical Failure Recording

FailureRecorder handles technical database exceptions using
three processing stages.

| Stage | Description | Reported Outcome |
|---|---|---|
| CONNECT | Database connection failure | FAILED |
| PROCESS | Database processing failure | FAILED |
| COMMIT | Transaction commit could not be confirmed | UNKNOWN |

Failure information is recorded through a separate JDBC connection
so that it can survive rollback of the original transaction.

### 10.3 Enhanced Failure Audit Fields

The enhanced failure audit schema captures:

- Failure ID.
- Transaction ID.
- Transaction type.
- Source account ID.
- Destination account ID.
- Requested amount.
- Execution duration.
- Failure stage.
- Error category.
- Failure reason.
- SQL state.
- Vendor error code.
- Recording timestamp.

Migration 09 introduces account identifiers, amount and
execution duration while preserving existing failure records.

### 10.4 Account Ownership Lookup Failures

Database failures during account ownership retrieval generate
structured logs using the ACCOUNT_LOOKUP stage.

The application preserves the original exception and avoids
recording unverified account ownership in customer history.

### 10.5 Post-Commit Cleanup Failures

If connection cleanup fails after a confirmed database commit,
the banking service preserves the confirmed transaction outcome.

The cleanup error is logged separately under the
CONNECTION_CLEANUP category.

## 11. Frontend Transaction and Retry Architecture

The frontend validates transaction inputs and displays a
confirmation dialog before submitting a new request.

```mermaid
flowchart TD

    A["Enter Transaction Details"] --> B{"Valid Input?"}

    B -- No --> C["Display Validation Message"]
    C --> A

    B -- Yes --> D["Review Transaction"]

    D --> E{"User Confirms?"}
    E -- No --> A

    E -- Yes --> F["Generate Transaction ID"]
    F --> G["Submit API Request"]

    G --> H{"API Result"}

    H -->|SUCCESS| I["Display Success"]
    H -->|REJECTED| J["Display Rejection"]
    H -->|INVALID| K["Allow Input Correction"]
    H -->|DUPLICATE| L["Check Original Outcome"]
    H -->|BUSY| M["Preserve Original Request"]
    H -->|UNCONFIRMED| M
    H -->|FAILED| N["Display Failure"]

    G -. Network Error .-> M

    M --> O["Retry with Same Transaction ID"]
    O --> G

    I --> P["Refresh Accounts and History"]
    J --> P
    L --> P
    K --> A

    classDef success fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef warning fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef failure fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef process fill:#dbeafe,stroke:#2563eb,color:#172554

    class I,P success
    class B,E,H,M,O,L warning
    class C,J,K,N failure
    class A,D,F,G process
```

### Retry and Validation Features

- Unique client-generated transaction IDs.
- Transaction confirmation before submission.
- Prevention of simultaneous duplicate submissions.
- Active account selection.
- Same-account transfer validation.
- Positive monetary amount validation.
- API response status verification.
- Transaction ID consistency verification.
- Handling invalid responses without a transaction ID.
- Preservation of unconfirmed requests during the current form session.
- Automatic account and transaction history refresh for relevant outcomes.

The frontend retains the original transaction ID when retrying
BUSY or UNCONFIRMED requests.

## 12. Logging and Observability Architecture

The application uses SLF4J with Logback for structured logging.

```mermaid
flowchart TD

    Services["Banking Services"]
    Submission["TransactionSubmissionService"]
    Failure["FailureRecorder"]

    Services --> SLF["SLF4J"]
    Submission --> SLF
    Failure --> SLF

    SLF --> Logback["Logback Configuration"]

    Logback --> Console["Console Appender"]
    Logback --> File["Rolling File Appender"]

    File --> Active["banking-system.log"]
    File --> Archive["Compressed Log Archives"]

    classDef service fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef logger fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef storage fill:#dcfce7,stroke:#16a34a,color:#14532d

    class Services,Submission,Failure service
    class SLF,Logback logger
    class Console,File,Active,Archive storage
```

### Logging Levels

| Level | Usage |
|---|---|
| DEBUG | Diagnostic information and failure persistence confirmation |
| INFO | Successful banking operations |
| WARN | Business rejections |
| ERROR | Technical exceptions and connection cleanup failures |

### Structured Logging Fields

- Timestamp.
- Logging level.
- Thread name.
- Logger class.
- Transaction ID.
- Operation type.
- Masked account identifiers.
- Transaction result.
- Execution duration.
- Failure stage.
- Error category.
- SQL state.
- Vendor error code.

Fields are included according to the type of event being logged.

### Log File Configuration

| Property | Value |
|---|---|
| Active log file | logs/banking-system.log |
| Archive directory | logs/archive/ |
| Maximum individual file size | 10 MB |
| Maximum history | 30 days |
| Total archive size limit | 500 MB |
| Default logging level | INFO |

The logging level can be adjusted using the BANKING_LOG_LEVEL
configuration property.

Sensitive database credentials are excluded from application
transaction logs.

## 13. Performance Benchmark Architecture

The benchmark subsystem evaluates transaction processing
performance under different worker configurations.

```mermaid
flowchart TD

    Start["BenchmarkRunner"]
    Setup["BenchmarkSetup"]
    Validate{"Starting State Valid?"}
    Stop["Stop Benchmark"]
    Generator["WorkloadGenerator"]
    Requests["50,000 Transaction Requests"]
    Workers["TransactionProcessor"]
    Dispatcher["TransactionDispatcher"]
    Services["Banking Services"]
    Pool["HikariCP Connection Pool"]
    Database[("Benchmark Database")]
    Results["Collect Future Results"]
    Report["Performance Summary"]
    Integrity["SQL Integrity Verification"]

    Start --> Setup
    Setup --> Validate

    Validate -- No --> Stop
    Validate -- Yes --> Generator

    Generator --> Requests
    Requests --> Workers
    Workers --> Dispatcher
    Dispatcher --> Services
    Services --> Pool
    Pool --> Database

    Workers --> Results
    Results --> Report

    Database --> Integrity

    classDef process fill:#dbeafe,stroke:#2563eb,color:#172554
    classDef validation fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef success fill:#dcfce7,stroke:#16a34a,color:#14532d
    classDef failure fill:#fee2e2,stroke:#dc2626,color:#7f1d1d

    class Start,Setup,Generator,Requests,Workers,Dispatcher,Services,Pool process
    class Validate validation
    class Database,Results,Report,Integrity success
    class Stop failure
```

### Benchmark Configuration

| Parameter | Value |
|---|---:|
| Benchmark accounts | 100 |
| Account ID range | 2001–2100 |
| Initial balance per account | ₹10,000 |
| Total opening balance | ₹10,00,000 |
| Requests per configuration | 50,000 |
| Workload seed | 42 |
| Worker configurations | 1, 5, 10, 20 |
| Maximum pool size | 20 |
| Maximum outstanding requests | 100 |

### Starting-State Verification

BenchmarkSetup verifies:

- Correct benchmark database selection.
- Availability of all 100 benchmark accounts.
- Active account status.
- Correct opening balances.
- Empty transaction history.
- Empty technical failure history.

The benchmark stops when the required starting conditions
are not satisfied.

### Recorded Benchmark Results

| Workers | Successful | Rejected | Failed | Time (s) | Requests/s |
|---:|---:|---:|---:|---:|---:|
| 1 | 49,198 | 802 | 0 | 154.921 | 322.74 |
| 5 | 49,197 | 803 | 0 | 45.173 | 1,106.84 |
| 10 | 49,196 | 804 | 0 | 31.129 | 1,606.22 |
| 20 | 49,196 | 804 | 0 | 26.666 | 1,875.03 |

The fastest measured configuration achieved a 5.81x speedup
over the single-worker configuration.

### Post-Benchmark Verification

The database integrity verification script checks for:

- Negative account balances.
- Duplicate transaction identifiers.
- Transaction outcome distribution.
- Technical failure records.
- Combined balance reconciliation.
- Individual account balance reconciliation.

## 14. Automated Testing Architecture

The application uses JUnit 5, Mockito and MockMvc to verify
business operations, concurrency and REST endpoints.

| Testing Category | Coverage |
|---|---|
| Unit testing | Validation, workload generation and queue behaviour |
| Integration testing | JDBC transactions, account balances and history |
| Concurrency testing | Simultaneous withdrawals and opposite-direction transfers |
| Idempotency testing | Duplicate transaction prevention |
| Failure testing | Rollback, technical failure persistence and cleanup |
| Audit testing | Account identifiers, requested amounts and execution duration |
| Controller testing | REST responses and HTTP status codes |
| Service testing | Account ownership and transaction submission |

### Latest Verified Test Results

| Metric | Result |
|---|---:|
| Test classes | 11 |
| Tests executed | 68 |
| Passed | 68 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |

## 15. Architectural Limitations

The current implementation uses a demonstration customer
and local MySQL databases.

Potential future enhancements include:

- Customer authentication and role-based authorization.
- Connection pooling for the web application.
- Persistent recovery of unconfirmed client requests.
- Server-side transaction history pagination.
- Database lock-wait monitoring.
- Connection pool utilization monitoring.
- Controlled retries for confirmed transient failures.
- Repeated benchmark measurements across different environments.

## 16. Related Documentation

- [Project README](../README.md)
- [ER Diagram](er-diagram.md)
- [Transaction Design Notes](design-notes.md)
- [SQL Query Analysis](sql-analysis.md)
- [Performance Analysis](performance-analysis.md)
- [Frontend Verification](frontend-verification.md)
- [Sample Structured Logs](sample-transactions.log)
- [Failure Audit Migration](../sql/09_enhance_failure_audit.sql)
- [Database Integrity Verification](../sql/08_integrity_verification.sql)