# NexaBank | Multi-Threaded Banking Transaction Processing System

![Java 22](https://img.shields.io/badge/Java-22-174A7E)
![Spring Boot 4.2.0](https://img.shields.io/badge/Spring_Boot-4.2.0-397521)
![React 19](https://img.shields.io/badge/React-19-156A85)
![MySQL 8](https://img.shields.io/badge/MySQL-8-315C83)

NexaBank is a local banking demo built to answer a concurrency question. **What happens when two withdrawals arrive at the same time and the account can cover only one?** Each worker locks the account before checking its balance. The second worker sees the first worker’s committed balance and rejects the withdrawal if funds are insufficient.

The React dashboard lets a demo customer view balances, make deposits, withdraw funds, transfer between accounts and review recent transactions. A separate Java benchmark exercises the same banking operations against an isolated MySQL database.

[Application Preview](#application-preview) · [Quick start](#quick-start) · [REST API](#rest-api) · [Verification](#verification) · [Benchmark](#benchmark) · [Documentation](#documentation)

## Application Preview

### Banking Dashboard

The NexaBank dashboard provides an overview of linked accounts,
available balances, account status and banking operations.

![NexaBank Dashboard](docs/screenshots/dashboard.png)

### Transaction Workflow

<details>
<summary><strong>1. Fund Transfer</strong></summary>

Select the source and destination accounts, enter the transfer
amount or choose a predefined amount.

![Fund Transfer](docs/screenshots/transfer.png)

</details>

<details>
<summary><strong>2. Transaction Confirmation</strong></summary>

Review the transaction type, amount and account details before
confirming the transfer.

![Transfer Confirmation](docs/screenshots/transfer-confirmation.png)

</details>

<details>
<summary><strong>3. Successful Transaction</strong></summary>

A successful transaction displays a confirmation notification
and a unique transaction ID for future reference.

![Successful Transaction](docs/screenshots/transaction-success.png)

</details>

<details>
<summary><strong>4. Rejected Transaction</strong></summary>

The application displays a rejection notification when a business
rule prevents a transaction, such as insufficient balance.

![Rejected Transaction](docs/screenshots/transaction-rejected.png)

</details>

<details>
<summary><strong>5. Transaction History</strong></summary>

Review recent transactions with timestamps, transaction IDs,
amounts, account details, statuses and outcome reasons.

The interface supports:

- Search by transaction ID or account.
- Filter by transaction type.
- Filter by transaction status.
- Colour-coded transaction outcomes.
- Paginated transaction records.

![Transaction History](docs/screenshots/transaction-history.png)

</details>

---

## Quick start

Use JDK 22, Maven or IntelliJ IDEA with bundled Maven, MySQL 8 with InnoDB and strict SQL mode, and Node.js with npm. The frontend was tested with Node.js 22.16.0. Run commands from the repository root.

~~~powershell
git clone https://github.com/SachinSanap2803/Multi-Threaded-Banking-Transaction-Processing-System.git
Set-Location Multi-Threaded-Banking-Transaction-Processing-System
~~~

### 1. Prepare MySQL

On a fresh local instance, run these scripts in order in MySQL Workbench. The setup account needs permission to create schemas and tables. Integration tests also create temporary tables and write test data.

| Script                                                               | Purpose |
|----------------------------------------------------------------------|---|
| [00_create_demo_database.sql](sql/00_create_demo_database.sql)       | Create the demo customer and accounts |
| [01_create_bank_transaction.sql](sql/01_create_bank_transaction.sql) | Create transaction history |
| [02_setup_benchmark.sql](sql/02_setup_benchmark.sql)                 | Prepare 100 accounts in the separate benchmark schema |
| [07_failed_transaction.sql](sql/07_failed_transaction.sql)           | Create failure tables in both schemas |
| [09_failed_transaction.sql](sql/09_failed_transaction.sql)           | 	Add account IDs, amount and elapsed time to both failure tables |

Run migration 09 once, after 07 and before running the application or tests. For existing installations, check both tables first.

~~~sql
DESCRIBE banking_transaction_system.failed_transaction;
DESCRIBE banking_transaction_benchmark.failed_transaction;
~~~

Both tables should include `source_account_id`, `destination_account_id`, `amount` and `duration_ms`. If both already have these columns, skip migration 09. If only one table has been upgraded, apply only the missing table’s ALTER statement. Older records may have NULL values in the new columns.

Create a local `.env` file beside [pom.xml](pom.xml). Replace the placeholders with your local credentials and keep this file out of Git.

~~~dotenv
DB_URL=jdbc:mysql://localhost:3306/banking_transaction_system
DB_USER=your_mysql_username
DB_PASSWORD=your_mysql_password
~~~

### 2. Start the backend

Open `pom.xml` in IntelliJ IDEA as a Maven project, select JDK 22 and let Maven load the dependencies. Run [BankingWebApplication](src/main/java/com/banking/BankingWebApplication.java) with the repository root as the working directory. Leave the benchmark VM option unset.

Check the API from PowerShell.

~~~powershell
Invoke-RestMethod -Uri http://127.0.0.1:8080/api/accounts
~~~

A fresh demo has ₹10,000.00 in account 1001 and ₹2,000.00 in account 1002. Later runs reflect previous transactions.

### 3. Start the dashboard

~~~powershell
npm --prefix frontend ci
npm --prefix frontend run dev
~~~

Open the local URL printed by Vite, usually [localhost:5173](http://localhost:5173). The [Vite development proxy](frontend/vite.config.js) forwards requests under `/api` to `http://127.0.0.1:8080`.

Try transferring ₹1.00 from 1001 to 1002. Check that one balance decreases, the other increases and the combined balance stays the same. The transaction ID in the result should match the entry in recent history.

**Demo scope.** The web application uses customer ID 1. It checks selected accounts against that customer’s accounts. It has no customer login. Use local test data only.

### Optional console demo

Run `com.banking.Main` in IntelliJ. Enter `yes` to transfer ₹3,000 from 1001 to 1002 or `no` to exit. On fresh accounts, a successful transfer leaves ₹7,000 and ₹5,000. The console and web application share demo balances.

## How transactions work

| Component | Responsibility |
|---|---|
| [React frontend](frontend/src) | Displays accounts, validates form inputs and refreshes history |
| [Spring MVC controllers](src/main/java/com/banking/controller) | Handle HTTP requests and map outcomes to responses |
| [Application services](src/main/java/com/banking/service) | Coordinate account lookup, ownership checks, submission and history |
| [TransactionProcessor](src/main/java/com/banking/TransactionProcessor.java) and [TransactionDispatcher](src/main/java/com/banking/TransactionDispatcher.java) | Bound queued work and route each request to the correct operation |
| [TransactionRepository](src/main/java/com/banking/TransactionRepository.java) and [read repositories](src/main/java/com/banking/repository) | Register IDs, record outcomes and query accounts and history |
| [FailureRecorder](src/main/java/com/banking/FailureRecorder.java) | Log technical errors and attempt to persist them on a separate connection |

The operation services manage JDBC transactions and account updates directly. Amounts use Java `BigDecimal` and MySQL `DECIMAL(15,2)`.

1. **Register the ID.** The primary key on `bank_transaction.transaction_id` prevents a duplicate request from applying the same balance change twice.
2. **Lock and validate.** Operations use `SELECT ... FOR UPDATE`. Transfers lock accounts in ascending ID order to reduce deadlock risk.
3. **Commit the outcome.** A successful transfer commits its debit, credit and history entry together. A business rejection records the reason without changing balances.
4. **Handle failures.** Processing errors trigger a rollback attempt. A commit error can leave the outcome uncertain. Check the original ID before retrying.

See the [architecture diagrams](docs/architecture.md), [ER diagram](docs/er-diagram.md) and [design notes](docs/design-notes.md).

## REST API

| Method | Path | Result |
|---|---|---|
| GET | `/api/accounts` | Demo customer’s accounts, balances and statuses |
| GET | `/api/transactions` | Recent transactions and outcome reasons |
| POST | `/api/transactions` | Submit a deposit, withdrawal or transfer |

Example transfer request for the local demo. Sending it changes the demo balances if successful.

~~~json
{
  "transactionId": "demo-transfer-001",
  "type": "TRANSFER",
  "sourceAccountId": 1001,
  "destinationAccountId": 1002,
  "amount": "1.00"
}
~~~

For `DEPOSIT`, set the source to `null`. For `WITHDRAWAL`, set the destination to `null`. A transfer needs two different accounts. Use a new ID for each new operation and retain the original ID for retries.

| HTTP | Application status | Client action |
|---|---|---|
| 200 | SUCCESS | Refresh balances and history |
| 400 | INVALID | Correct the request |
| 409 | DUPLICATE | Check the original transaction |
| 422 | REJECTED | Read the business reason in history |
| 500 | FAILED | Check the recorded outcome and logs |
| 503 | BUSY | Retry later with the same ID |
| 503 | UNCONFIRMED | Verify the original outcome before retrying |

## Verification

Start MySQL and use the demo configuration for tests. Run the following commands or use **Maven → Lifecycle → test** in IntelliJ for the Java suite.

~~~powershell
mvn test
npm --prefix frontend run build
~~~

| Check on 15 December 2026 | Recorded result |
|---|---|
| Maven test suite | 68 tests, 0 failures, 0 errors, 0 skipped in 1 min 55 s |
| Vite 7.3.8 production build | 2,227 modules transformed in 4.04 s, output in `frontend/dist` |

Vite reported two warnings about ignored `"use client"` directives in Lucide React. The build completed. The production build checks bundling. See [manual dashboard checks](docs/frontend-verification.md) for browser behavior.

The [Java tests](src/test/java/com/banking) cover concurrent withdrawals and transfers, duplicate IDs, rollback, failure recording, queue capacity and HTTP behavior. Lock-timeout tests intentionally wait for MySQL and can produce error logs during a passing run.

## Benchmark

**20 workers completed 50,000 requests in 26.666 seconds**, a 5.81× speedup over one worker. Each configuration used HikariCP with a maximum of 20 connections, 100 active accounts and the same generated workload using seed 42.

| Workers | Successful | Rejected | Failed | Seconds | Requests/s |
|---:|---:|---:|---:|---:|---:|
| 1 | 49,198 | 802 | 0 | 154.921 | 322.74 |
| 5 | 49,197 | 803 | 0 | 45.173 | 1,106.84 |
| 10 | 49,196 | 804 | 0 | 31.129 | 1,606.22 |
| 20 | 49,196 | 804 | 0 | 26.666 | 1,875.03 |

| Throughput | Elapsed time |
|---|---|
| ![Requests per second by worker count](docs/benchmark/throughput.png) | ![Seconds per batch by worker count](docs/benchmark/elapsed-time.png) |
| **Speedup** | **Parallel efficiency** |
| ![Speedup over one worker](docs/benchmark/speedup.png) | ![Efficiency by worker count](docs/benchmark/efficiency.png) |

Throughput includes business rejections. Concurrent lock acquisition can change which requests find sufficient funds. Each configuration has one recorded run. Twenty workers was the fastest configuration tested on this setup.

### Reproduce the benchmark

1. Create an IntelliJ Application configuration for `com.banking.BenchmarkRunner` with the repository root as its working directory.
2. Set the following VM option for this configuration only.

   ~~~text
   -Dbanking.benchmarkUrl=jdbc:mysql://localhost:3306/banking_transaction_benchmark
   ~~~

3. Start with 100 active accounts numbered 2001–2100, each holding ₹10,000, and empty benchmark history. Run `com.banking.BenchmarkSetup` with the same VM option to check the starting state.
4. Run separately with program arguments `1 50000`, `5 50000`, `10 50000` and `20 50000`.
5. After each run, save the summary and run [08_integrity_verification.sql](sql/08_integrity_verification.sql). Before the next run, use [03_reset_benchmark.sql](sql/03_reset_benchmark.sql). **The reset deletes seed-42 simulation history and resets benchmark balances.** Keep the final run populated for reports.

### SQL reports and query plans

Run [04_reports.sql](sql/04_reports.sql) on the populated benchmark schema. For a fresh comparison, capture plans with [05_explain_queries.sql](sql/05_explain_queries.sql), apply [06_reporting_indexes.sql](sql/06_reporting_indexes.sql) once and capture the plans again. Skip index creation if those indexes already exist.

## Documentation

- [Architecture and request flow](docs/architecture.md)
- [Database relationships](docs/er-diagram.md)
- [Transaction boundaries, locking and idempotency](docs/design-notes.md)
- [Performance analysis and earlier connection experiments](docs/performance-analysis.md)
- [SQL execution plans and index choices](docs/sql-analysis.md)
- [Frontend verification](docs/frontend-verification.md)
- [Sample structured logs](docs/sample-transactions.log)

## Future work

- Introduce authenticated customer sessions and role-based authorization.
- Implement server-side pagination for large transaction histories.
- Extend connection pooling to the web application.
- Monitor database lock waits and connection acquisition times.
- Introduce controlled retries for confirmed transient database failures.

**Author** · [Sachin Sanap](https://github.com/SachinSanap2803)
