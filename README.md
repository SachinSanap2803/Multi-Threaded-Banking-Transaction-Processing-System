# Multi-Threaded Banking Transaction Processing System

A Java and MySQL application that processes deposits, withdrawals, and
account-to-account transfers. It uses database transactions, row locks, and
unique transaction IDs to protect account balances when requests run concurrently.

## Requirements

- JDK 22, matching the project's Maven compiler target
- MySQL 8 with InnoDB and strict SQL mode enabled
- Maven, or IntelliJ IDEA with its bundled Maven
- A MySQL account with permission to create the demo and benchmark schemas,
  create temporary tables for tests, and read and write project data

## Set up the project

1. Open `pom.xml` as a Maven project and select JDK 22.
2. In MySQL Workbench, run these scripts in order.
    - `sql/00_create_demo_database.sql` creates the demo customer and accounts.
    - `sql/01_create_bank_transaction.sql` creates transaction history.
    - `sql/02_setup_benchmark.sql` creates the benchmark database and 100 accounts.
    - `sql/07_failed_transaction.sql` creates failure records in both databases.
3. Create a local `.env` file beside `pom.xml` using the following keys.
   Keep the file excluded from Git.

```dotenv
DB_URL=jdbc:mysql://localhost:3306/banking_transaction_system
DB_USER=your_mysql_username
DB_PASSWORD=your_mysql_password
```

## Run the demo

Run `com.banking.Main` from IntelliJ with the project root as the working
directory. On a fresh setup, account 1001 has ₹10,000 and account 1002 has
₹2,000. Type `yes` to transfer ₹3,000 from 1001 to 1002, or `no` to exit.
A successful first transfer leaves balances of ₹7,000 and ₹5,000.

## Run the tests

Start MySQL and run `mvn test` from the project root, or select
**Maven → Lifecycle → test** in IntelliJ. Use the demo database for this run.

Verified on 10 December 2026: 16 tests passed across six classes, with
zero failures, errors, or skipped tests. Total Maven time was 1 minute
47 seconds. The suite covers duplicate requests, rollback, failure recording,
worker queue capacity, repeatable workload generation, and simultaneous
withdrawals. Two tests deliberately wait for a database lock timeout.

## Run the benchmark

Create an IntelliJ Application configuration for `com.banking.BenchmarkRunner`.
Use the project root as the working directory and set this VM option:

```text
-Dbanking.benchmarkUrl=jdbc:mysql://localhost:3306/banking_transaction_benchmark
```

Set **Program arguments** to `5 50000` for five workers and 50,000 requests.
The first argument controls the worker count. The second controls the number
of requests. The generator uses seed 42.

Before repeating a run, save its summary, run `sql/03_reset_benchmark.sql`,
and verify 100 ready accounts and zero remaining benchmark transactions.
Keep the final run populated for reporting.

The fastest recorded configuration used 20 workers and HikariCP. It completed
50,000 requests in 31.713 seconds at 1,576.63 requests/second, with 49,197
successful transactions, 803 business rejections, and zero technical failures.
The original one-worker measurement used a fresh connection per request.
The pooled 5-, 10-, and 20-worker measurements support the worker-scaling comparison.

## SQL reports and query plans

Run `sql/04_reports.sql` against the populated benchmark database for the five
reports. For a before-and-after index comparison, run `sql/05_explain_queries.sql`,
apply `sql/06_reporting_indexes.sql` once, and rerun the EXPLAIN queries.
The recorded benchmarks were taken before those reporting indexes were added.

## Project documentation

- [Architecture diagram](docs/architecture.md)
- [ER diagram](docs/er-diagram.md)
- [Transaction design and failure handling](docs/design-notes.md)
- [Benchmark results and analysis](docs/performance-analysis.md)
- [SQL query plans and index analysis](docs/sql-analysis.md)
- [Sample structured logs](docs/sample-transactions.log)