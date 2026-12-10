# Transaction Design Notes

## Transaction boundaries

Each deposit, withdrawal, or transfer runs inside a MySQL transaction. The
service disables auto-commit, registers the transaction ID, checks the business
rules, and records the outcome. A successful transfer commits the debit, credit,
and SUCCESS history row together. A business rejection commits its reason
without changing either balance.

## Account locking

The service uses SELECT ... FOR UPDATE before checking the balance. A second
worker accessing the same account waits for the first transaction to finish
and then checks the updated balance.

For example, if a ₹7,000 withdrawal succeeds against a ₹10,000 balance, a
concurrent ₹5,000 withdrawal sees ₹3,000 and is rejected. Transfers lock both
accounts in ascending account-ID order so transfers in opposite directions
acquire their locks in the same order. This reduces deadlock risk.

## Duplicate requests

The transaction_id primary key in bank_transaction enforces uniqueness.
The service attempts to register the request before changing any balance.
If the ID already exists, processing stops. The duplicate-transfer test
verifies that submitting the same ID twice produces one debit, one credit,
and one successful history row.

## Technical failures

The service attempts rollback when a SQL operation fails during a transaction.
FailureRecorder logs the transaction ID and the failure stage: CONNECT, PROCESS,
or COMMIT. It uses a separate connection to save the failure details so they
can survive rollback of the original request. If that write also fails, the
application emits an ERROR log.

A connection error during commit can leave the outcome uncertain. The
transaction ID lets the operator check the stored history before retrying.

## Reporting indexes

The benchmark database uses two additional indexes. The index on
(status, outcome_reason) supports the rejection report. The index on
(source_account_id, created_at DESC, transaction_id DESC) lets MySQL retrieve
an account’s latest outgoing requests in the requested order.

See [SQL query analysis](sql-analysis.md) for the measured execution plans
and [performance analysis](performance-analysis.md) for the worker benchmarks.